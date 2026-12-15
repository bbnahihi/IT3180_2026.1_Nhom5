package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;
import com.bluemoon.service.LateFeeService.*;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

public final class LateFeeRepository {
    private final Database database;

    public LateFeeRepository(Database database) {
        this.database = database;
    }

    static LocalDate today() {
        return LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
    }

    // The SERVICE row serializes policy changes and decisions, including first activation.
    private static Long serviceFee(Connection c, AppUser actor, boolean write) throws SQLException {
        try (var q = c.prepareStatement("SELECT id FROM app_users WHERE id=? AND role=? AND active AND session_version=? FOR SHARE")) {
            q.setLong(1, actor.id());
            q.setString(2, actor.role().name());
            q.setLong(3, actor.session() == null ? 0 : actor.session().version());
            try (var r = q.executeQuery()) {
                if (!r.next()) throw new SecurityException("Tài khoản không còn quyền truy cập.");
            }
        }
        try (var q = c.createStatement(); var r = q.executeQuery("""
                SELECT id, active AND required AND calculation_basis='PER_M2' AS eligible
                FROM fee_types WHERE code='SERVICE'
                """ + (write ? " FOR UPDATE" : " FOR SHARE"))) {
            return r.next() && r.getBoolean("eligible") ? r.getLong("id") : null;
        }
    }

    public Review review(AppUser actor) throws SQLException {
        if (actor.role() != Role.ADMIN && actor.role() != Role.ACCOUNTANT) throw new SecurityException();
        return AppRepository.inPaymentTransaction(database, c -> {
            Long fee = serviceFee(c, actor, false);
            var policy = policy(c);
            var date = today();
            var rows = fee == null || policy == null ? List.<Preview>of() : previews(c, fee, policy, date, null);
            return new Review(fee, policy, date, rows, history(c));
        });
    }

    public void changePolicy(AppUser actor, Long requested, Terms terms, boolean automatic) throws SQLException {
        if (actor.role() != Role.ADMIN) throw new SecurityException();
        AppRepository.inPaymentTransaction(database, c -> {
            Long fee = serviceFee(c, actor, true);
            if (terms == null) {
                try (var q = c.prepareStatement("""
                        INSERT INTO late_fee_policies(fee_type_id,enabled,changed_by)
                        SELECT fee_type_id,FALSE,? FROM late_fee_policies ORDER BY id DESC LIMIT 1
                        """)) {
                    q.setLong(1, actor.id());
                    q.executeUpdate();
                }
            } else {
                if (fee == null || !fee.equals(requested)) throw new IllegalArgumentException("Chỉ áp dụng cho phí dịch vụ SERVICE đang hoạt động, tính theo m².");
                try (var q = c.prepareStatement("""
                        INSERT INTO late_fee_policies(fee_type_id,enabled,grace_days,annual_percent,effective_from,approval_reference,changed_by,auto_on_issue)
                        VALUES (?,TRUE,?,?,?,?,?,?)
                        """)) {
                    q.setLong(1, fee);
                    q.setInt(2, terms.grace());
                    q.setBigDecimal(3, terms.rate());
                    q.setObject(4, terms.start());
                    q.setString(5, terms.reference());
                    q.setLong(6, actor.id());
                    q.setBoolean(7, automatic);
                    q.executeUpdate();
                }
            }
            return null;
        });
    }

    private static Policy policy(Connection c) throws SQLException {
        try (var q = c.createStatement(); var r = q.executeQuery("""
                SELECT p.* FROM late_fee_policies p JOIN fee_types f ON f.id=p.fee_type_id
                WHERE f.code='SERVICE' ORDER BY p.id DESC LIMIT 1 FOR SHARE
                """)) {
            if (!r.next() || !r.getBoolean("enabled")) return null;
            return new Policy(r.getLong("id"), r.getLong("fee_type_id"),
                    new Terms(r.getInt("grace_days"), r.getBigDecimal("annual_percent"),
                            r.getObject("effective_from", LocalDate.class), r.getString("approval_reference")),
                    r.getBoolean("auto_on_issue"));
        }
    }

    private static List<Preview> previews(Connection c, long fee, Policy policy, LocalDate date, Long source) throws SQLException {
        return previews(c, fee, policy, date, source, false);
    }

    static List<Preview> previewAtIssue(Connection c, LocalDate issue, LocalDate due, LocalDate date) throws SQLException {
        if (!YearMonth.from(date).equals(YearMonth.from(issue)) || date.isBefore(issue) || date.isAfter(due)) return List.of();
        var policy = policy(c);
        if (policy == null || !policy.automatic() || date.isBefore(policy.terms().start())) return List.of();
        return previews(c, policy.feeId(), policy, date, null, true);
    }

    private static List<Preview> previews(Connection c, long fee, Policy policy, LocalDate date, Long source,
                                           boolean issuing) throws SQLException {
        var result = new ArrayList<Preview>();
        String sql = """
                SELECT s.id, s.apartment_code_snapshot, p.period_year, p.period_month, p.due_date,
                       s.amount - %s AS principal, t.billing_period_id AS target
                FROM charges s JOIN billing_periods p ON p.id=s.billing_period_id
                LEFT JOIN billing_periods b ON b.period_year=? AND b.period_month=? AND NOT b.closed
                    AND ? BETWEEN b.issue_date AND b.due_date AND b.id<>p.id
                LEFT JOIN charges t ON t.billing_period_id=b.id AND t.apartment_id=s.apartment_id
                    AND t.fee_type_id=s.fee_type_id AND BINARY t.household_name_snapshot=s.household_name_snapshot
                    AND BINARY t.apartment_code_snapshot=s.apartment_code_snapshot
                WHERE s.fee_type_id=? AND s.calculation_basis_snapshot='PER_M2' AND p.due_date<?
                    AND NOT EXISTS (SELECT 1 FROM late_fee_decisions d WHERE d.source_charge_id=s.id)
                """.formatted(AppRepository.chargePaidSql("s.id"));
        // Before issue there is no target charge yet. Match the same household as the future SERVICE snapshot.
        if (issuing) sql += """
                AND EXISTS (SELECT 1 FROM apartments a JOIN fee_types f ON f.id=s.fee_type_id
                    WHERE a.id=s.apartment_id AND a.active AND f.active AND f.required AND f.calculation_basis='PER_M2'
                    AND (a.household_move_in_date IS NULL OR a.household_move_in_date < ?)
                    AND BINARY a.code=s.apartment_code_snapshot AND BINARY a.household_name=s.household_name_snapshot)
                """;
        try (var q = c.prepareStatement(sql + (source == null ? " ORDER BY s.id" : " AND s.id=? FOR SHARE"))) {
            q.setInt(1, date.getYear());
            q.setInt(2, date.getMonthValue());
            q.setObject(3, date);
            q.setLong(4, fee);
            q.setObject(5, date);
            if (source != null) q.setLong(6, source);
            if (issuing) q.setObject(6, date.withDayOfMonth(1).plusMonths(1));
            try (var r = q.executeQuery()) {
                while (r.next()) {
                    var due = r.getObject("due_date", LocalDate.class);
                    var principal = r.getBigDecimal("principal");
                    int days = policy.terms().days(due, date);
                    var amount = policy.terms().interest(principal, days);
                    if (amount.signum() <= 0 || (issuing && amount.precision() > 13)) continue;
                    result.add(new Preview(r.getLong("id"), r.getString("apartment_code_snapshot"),
                            YearMonth.of(r.getInt("period_year"), r.getInt("period_month")), due, principal, days,
                            amount, date, r.getObject("target", Long.class), policy.id()));
                }
            }
        }
        return result;
    }

    public void decide(AppUser actor, long source, String token, String reason) throws SQLException {
        if (actor.role() != Role.ACCOUNTANT) throw new SecurityException();
        AppRepository.inPaymentTransaction(database, c -> {
            Long fee = serviceFee(c, actor, true);
            var policy = policy(c);
            if (fee == null || policy == null) throw new IllegalStateException("Chưa có chính sách khả dụng.");
            AppRepository.lockChargeLedger(c, source);
            var rows = previews(c, fee, policy, today(), source);
            if (rows.isEmpty() || !rows.getFirst().token().equals(token)) {
                throw new IllegalStateException("Khoản thu hoặc chính sách đã thay đổi. Hãy xem lại bảng dự tính.");
            }
            saveDecision(c, rows.getFirst(), actor.id(), reason, false);
            return null;
        });
    }

    // Lock the source ledgers before issuance takes its repeatable-read snapshot.
    static Policy lockForIssue(Connection c, LocalDate issueDate, LocalDate dueDate, LocalDate date) throws SQLException {
        if (!YearMonth.from(date).equals(YearMonth.from(issueDate)) || date.isBefore(issueDate) || date.isAfter(dueDate)) return null;
        try (var q = c.createStatement(); var r = q.executeQuery("""
                SELECT id FROM fee_types WHERE code='SERVICE' AND active AND required
                    AND calculation_basis='PER_M2' FOR UPDATE
                """)) {
            if (!r.next()) return null;
        }
        var policy = policy(c);
        if (policy == null || !policy.automatic() || date.isBefore(policy.terms().start())) return null;
        try (var q = c.prepareStatement("""
                SELECT s.id FROM charges s JOIN billing_periods p ON p.id=s.billing_period_id
                WHERE s.fee_type_id=? AND p.due_date<? AND s.calculation_basis_snapshot='PER_M2'
                  AND NOT EXISTS (SELECT 1 FROM late_fee_decisions d WHERE d.source_charge_id=s.id)
                ORDER BY s.id FOR UPDATE OF s
                """)) {
            q.setLong(1, policy.feeId());
            q.setObject(2, date);
            try (var rows = q.executeQuery()) { while (rows.next()) { /* hold locks until commit */ } }
        }
        return policy;
    }

    static List<Preview> postAtIssue(Connection c, Policy policy, LocalDate date, long periodId, long actor) throws SQLException {
        if (policy == null) return List.of();
        var posted = new ArrayList<Preview>();
        for (var row : previews(c, policy.feeId(), policy, date, null)) {
            if (!row.canPost() || row.target() != periodId) continue;
            saveDecision(c, row, actor, null, true);
            posted.add(row);
        }
        return posted;
    }

    private static void saveDecision(Connection c, Preview row, long actor, String reason, boolean automatic) throws SQLException {
        Long posted = reason == null ? post(c, row) : null;
        try (var q = c.prepareStatement("""
                INSERT INTO late_fee_decisions(source_charge_id,policy_id,due_date,as_of_date,principal,
                    interest_days,interest_amount,posted_charge_id,waiver_reason,decided_by,automatic) VALUES (?,?,?,?,?,?,?,?,?,?,?)
                """)) {
            q.setLong(1, row.source());
            q.setLong(2, row.policyId());
            q.setObject(3, row.due());
            q.setObject(4, row.today());
            q.setBigDecimal(5, row.principal());
            q.setInt(6, row.days());
            q.setBigDecimal(7, row.amount());
            q.setObject(8, posted);
            q.setString(9, reason);
            q.setLong(10, actor);
            q.setBoolean(11, automatic);
            q.executeUpdate();
        }
    }

    private static long post(Connection c, Preview row) throws SQLException {
        if (!row.canPost()) throw new IllegalStateException("Cần kỳ hiện tại đang mở, còn hạn, cùng hộ và số tiền hợp lệ.");
        PeriodLock.requireOpen(c, row.today());
        long type = postingType(c, row.month());
        try (var q = c.prepareStatement("""
                INSERT INTO charges(billing_period_id, apartment_id, fee_type_id, apartment_code_snapshot,
                    household_name_snapshot, calculation_basis_snapshot, quantity_snapshot, unit_price_snapshot, amount)
                SELECT ?,apartment_id,?,apartment_code_snapshot,household_name_snapshot,'FIXED',1,?,? FROM charges WHERE id=?
                """, Statement.RETURN_GENERATED_KEYS)) {
            q.setLong(1, row.target());
            q.setLong(2, type);
            q.setBigDecimal(3, row.amount());
            q.setBigDecimal(4, row.amount());
            q.setLong(5, row.source());
            q.executeUpdate();
            try (var keys = q.getGeneratedKeys()) {
                if (!keys.next()) throw new SQLException("Không tạo được khoản lãi.");
                return keys.getLong(1);
            }
        }
    }

    // One type per source month preserves the ledger's apartment/type/period key. Never rate or auto-issue it.
    private static long postingType(Connection c, YearMonth month) throws SQLException {
        String code = "BM_LATE_SERVICE_" + month;
        String name = "Lãi chậm nộp phí dịch vụ " + month;
        try (var q = c.prepareStatement("SELECT id,name,active,required,calculation_basis FROM fee_types WHERE code=? FOR UPDATE")) {
            q.setString(1, code);
            try (var r = q.executeQuery()) {
                if (r.next()) {
                    if (r.getBoolean("active") || r.getBoolean("required") || !name.equals(r.getString("name"))
                            || !"FIXED".equals(r.getString("calculation_basis"))) throw new IllegalStateException("Mã khoản lãi đã được sử dụng.");
                    return r.getLong("id");
                }
            }
        }
        try (var q = c.prepareStatement("INSERT INTO fee_types(code,name,required,calculation_basis,active) VALUES (?,?,FALSE,'FIXED',FALSE)", Statement.RETURN_GENERATED_KEYS)) {
            q.setString(1, code);
            q.setString(2, name);
            q.executeUpdate();
            try (var keys = q.getGeneratedKeys()) {
                if (!keys.next()) throw new SQLException("Không tạo được loại khoản lãi.");
                return keys.getLong(1);
            }
        }
    }

    private static List<Decision> history(Connection c) throws SQLException {
        var result = new ArrayList<Decision>();
        try (var q = c.createStatement(); var r = q.executeQuery("""
                SELECT d.*, s.apartment_code_snapshot, u.username, p.approval_reference FROM late_fee_decisions d
                JOIN charges s ON s.id=d.source_charge_id JOIN app_users u ON u.id=d.decided_by
                JOIN late_fee_policies p ON p.id=d.policy_id ORDER BY d.decided_at DESC,d.source_charge_id ASC LIMIT 100
                """)) {
            while (r.next()) result.add(new Decision(r.getLong("source_charge_id"), r.getString("apartment_code_snapshot"),
                    r.getObject("decided_at", LocalDateTime.class), r.getString("username"), r.getBigDecimal("principal"),
                    r.getInt("interest_days"), r.getBigDecimal("interest_amount"), r.getString("approval_reference"),
                    r.getObject("posted_charge_id", Long.class), r.getString("waiver_reason"), r.getBoolean("automatic")));
        }
        return result;
    }
}
