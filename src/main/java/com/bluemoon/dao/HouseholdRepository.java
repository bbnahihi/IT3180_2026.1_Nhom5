package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.HouseholdService.Candidate;
import com.bluemoon.service.SessionExpiredException;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.bluemoon.dao.AppRepository.executeAccountUpdate;

public final class HouseholdRepository {
    private static final String VERIFIED = """
            FROM app_users u JOIN apartments a ON a.id = u.apartment_id AND a.active
            JOIN household_accounts h ON h.user_id = u.id
            JOIN account_recovery r ON r.user_id = u.id AND r.verified_phone = u.phone
            JOIN residents p ON p.id = r.resident_id AND p.id = h.current_resident_id AND p.apartment_id = a.id
                AND p.active_national_id = r.verified_national_id AND p.move_in_date <= CURRENT_DATE
            WHERE u.active AND u.role = 'RESIDENT'
            """;
    private static final String MEMBER = """
            SELECT a.id, a.code, p.id, p.full_name FROM residents p
            JOIN apartments a ON a.id = p.apartment_id AND a.active
            LEFT JOIN household_accounts h ON h.current_resident_id = p.id
            WHERE a.id = ? AND p.relationship <> 'HEAD' AND p.move_in_date <= CURRENT_DATE
                AND p.active_national_id IS NOT NULL AND h.user_id IS NULL
            """;
    private final Database database;

    public HouseholdRepository(Database database) { this.database = database; }

    public List<Candidate> candidates(AppUser user) throws SQLException {
        return AppRepository.inPaymentTransaction(database, connection -> {
            boolean admin = user.role() == Role.ADMIN;
            if (admin) requireAdmin(connection, user);
            else if (!verifiedHead(connection, user)) return List.of();
            String sql = admin ? "SELECT a.id, a.code, p.id, p.full_name " + VERIFIED + " AND p.relationship <> 'HEAD'"
                    : MEMBER;
            var choices = new ArrayList<Candidate>();
            try (var query = connection.prepareStatement(sql + " ORDER BY a.code, p.full_name, p.id")) {
                if (!admin) query.setLong(1, user.apartmentId());
                try (var rows = query.executeQuery()) {
                    while (rows.next()) choices.add(new Candidate(rows.getLong(1), rows.getString(2), rows.getLong(3), rows.getString(4)));
                }
            }
            return choices;
        });
    }

    private static boolean verifiedHead(Connection connection, AppUser user) throws SQLException {
        if (user.role() != Role.RESIDENT || user.apartmentId() == null) return false;
        try (var query = connection.prepareStatement("SELECT u.id " + VERIFIED + """
                AND p.relationship = 'HEAD' AND u.id = ? AND u.session_version = ? AND a.id = ? FOR UPDATE
                """)) {
            query.setLong(1, user.id());
            query.setLong(2, user.session().version());
            query.setLong(3, user.apartmentId());
            try (var rows = query.executeQuery()) { return rows.next(); }
        }
    }

    private static void requireAdmin(Connection connection, AppUser user) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT id FROM app_users WHERE id = ? AND session_version = ? AND role = 'ADMIN' AND active FOR UPDATE
                """)) {
            query.setLong(1, user.id());
            query.setLong(2, user.session().version());
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new SessionExpiredException();
            }
        }
    }

    public void create(AppUser actor, long residentId, String phone, String hash) throws SQLException {
        AppRepository.inPaymentTransaction(database, connection -> {
            if (!verifiedHead(connection, actor)) throw new SecurityException("Chỉ chủ hộ đã xác minh mới được tạo tài khoản phụ.");
            String name;
            try (var query = connection.prepareStatement(MEMBER + " AND p.id = ? FOR UPDATE")) {
                query.setLong(1, actor.apartmentId());
                query.setLong(2, residentId);
                try (var rows = query.executeQuery()) {
                    if (!rows.next()) throw new IllegalArgumentException("Chọn thành viên đang ở cùng hộ, có giấy tờ và chưa có tài khoản.");
                    name = rows.getString(4);
                }
            }
            long id = AppRepository.insertUser(connection, "member." + UUID.randomUUID(), hash, name, Role.RESIDENT,
                    actor.apartmentId(), null, phone);
            executeAccountUpdate(connection, "INSERT INTO household_accounts(user_id, resident_id, created_by) VALUES (?,?,?)",
                    id, residentId, actor.id());
            return null;
        });
    }

    public void handover(AppUser admin, long apartmentId, long residentId) throws SQLException {
        AppRepository.inPaymentTransaction(database, connection -> {
            requireAdmin(connection, admin);
            long recipient;
            try (var query = connection.prepareStatement("SELECT u.id " + VERIFIED
                    + " AND a.id = ? AND p.id = ? AND p.relationship <> 'HEAD' FOR UPDATE")) {
                query.setLong(1, apartmentId);
                query.setLong(2, residentId);
                try (var row = query.executeQuery()) {
                    if (!row.next()) throw new IllegalArgumentException("Chọn thành viên đã xác minh trong căn hộ cần bàn giao.");
                    recipient = row.getLong(1);
                }
            }
            // Confirming an old submission later would create a new receipt containing the previous payer's details.
            try (var query = connection.prepareStatement("""
                    SELECT s.id FROM transfer_submissions s JOIN charges c ON c.id = s.charge_id
                    WHERE c.apartment_id = ? AND s.status = 'PENDING' LIMIT 1 FOR UPDATE
                    """)) {
                query.setLong(1, apartmentId);
                try (var row = query.executeQuery()) {
                    if (row.next()) throw new IllegalArgumentException("Cần xử lý các báo chuyển khoản đang chờ trước khi bàn giao.");
                }
            }
            // IDs cut off pre-handover details even for backdated entries or two operations in one second.
            if (executeAccountUpdate(connection, """
                    INSERT INTO household_handovers(apartment_id, previous_head_id, new_head_id, recipient_id, changed_by,
                                                    last_payment, last_contribution, last_notice)
                    SELECT apartment_id, id, ?, ?, ?, COALESCE((SELECT MAX(id) FROM payments), 0),
                           COALESCE((SELECT MAX(id) FROM contributions), 0), COALESCE((SELECT MAX(id) FROM resident_notices), 0)
                    FROM residents WHERE head_apartment_id = ?
                    """, residentId, recipient, admin.id(), apartmentId) != 1) {
                throw new IllegalArgumentException("Căn hộ cần có chủ hộ hiện tại để bàn giao.");
            }
            executeAccountUpdate(connection, "UPDATE residents SET relationship = 'OTHER' WHERE head_apartment_id = ?", apartmentId);
            executeAccountUpdate(connection, "UPDATE residents SET relationship = 'HEAD' WHERE id = ?", residentId);
            executeAccountUpdate(connection, """
                    UPDATE apartments a JOIN residents p ON p.head_apartment_id = a.id JOIN app_users u ON u.id = ?
                    SET a.household_name = p.full_name, a.contact_phone = u.phone WHERE a.id = ?
                    """, recipient, apartmentId);
            executeAccountUpdate(connection, """
                    UPDATE app_users SET active = (id = ?), session_version = session_version + 1
                    WHERE apartment_id = ? AND role = 'RESIDENT'
                    """, recipient, apartmentId);
            // Remember legacy accounts too so a later unlock cannot restore the previous household's access.
            executeAccountUpdate(connection, """
                    INSERT INTO household_accounts(user_id, revoked_at)
                    SELECT id, CURRENT_TIMESTAMP FROM app_users WHERE apartment_id = ? AND role = 'RESIDENT' AND id <> ?
                    ON DUPLICATE KEY UPDATE revoked_at = COALESCE(revoked_at, CURRENT_TIMESTAMP)
                    """, apartmentId, recipient);
            executeAccountUpdate(connection, """
                    DELETE r FROM account_recovery r JOIN app_users u ON u.id = r.user_id
                    WHERE u.apartment_id = ? AND u.id <> ?
                    """, apartmentId, recipient);
            executeAccountUpdate(connection, "UPDATE account_recovery SET challenge_id = NULL, otp_mac = NULL WHERE user_id = ?", recipient);
            return null;
        });
    }
}
