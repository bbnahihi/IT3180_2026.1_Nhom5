package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.model.Domain.AppUser;
import com.bluemoon.model.Domain.Role;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class CommunityRepository {
    public record Rating(long requestId, String apartment, String subject, Integer stars, String comment) {}
    public record Guest(long id, String apartment, String name, LocalDate arrival, LocalDate departure, String status) {
        public String statusLabel() {
            return switch (status) {
                case "APPROVED" -> "Đã duyệt";
                case "REJECTED" -> "Từ chối";
                default -> "Chờ duyệt";
            };
        }
    }
    public record Option(long id, String label, long votes) {}
    public record Poll(long id, String question, boolean closed, boolean voted, List<Option> options) {
        public long total() { return options.stream().mapToLong(Option::votes).sum(); }
        public String statusLabel() { return closed ? "Đã đóng" : voted ? "Căn hộ đã bỏ phiếu" : "Đang mở"; }
    }

    private final Database database;

    public CommunityRepository(Database database) {
        this.database = database;
    }

    @FunctionalInterface private interface Work<T> { T run(Connection connection) throws SQLException; }

    private <T> T transact(AppUser user, Role role, Work<T> work) throws SQLException {
        if (user.role() != role) throw new SecurityException("Tài khoản không có quyền thực hiện thao tác này.");
        try (var connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                // Keep the actor's role and apartment valid until the operation commits.
                try (var check = connection.prepareStatement("""
                        SELECT u.session_version FROM app_users u LEFT JOIN apartments a ON a.id = u.apartment_id
                        WHERE u.id = ? AND u.active AND u.role = ? AND u.apartment_id <=> ?
                          AND (u.role = 'ADMIN' OR (u.role = 'RESIDENT' AND a.active)) FOR SHARE
                        """)) {
                    check.setLong(1, user.id());
                    check.setString(2, user.role().name());
                    check.setObject(3, user.apartmentId());
                    try (var rows = check.executeQuery()) {
                        if (!rows.next() || user.session() != null && user.session().version() != rows.getLong(1)) {
                            throw new SecurityException("Tài khoản hoặc căn hộ không còn hợp lệ.");
                        }
                    }
                }
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException error) {
                connection.rollback();
                throw error;
            }
        }
    }

    public List<Rating> ratings(AppUser user) throws SQLException {
        return transact(user, user.role(), connection -> {
            var result = new ArrayList<Rating>();
            try (var query = connection.prepareStatement("""
                    SELECT r.id, a.code, r.subject, m.stars, m.feedback
                    FROM resident_requests r JOIN apartments a ON a.id = r.apartment_id
                    LEFT JOIN maintenance_ratings m ON m.request_id = r.id
                    WHERE r.category = 'MAINTENANCE' AND r.status = 'RESOLVED'
                      AND (? OR (r.apartment_id = ? AND r.created_by = ?))
                    ORDER BY r.updated_at DESC, r.id DESC
                    """)) {
                query.setBoolean(1, user.role() == Role.ADMIN);
                query.setObject(2, user.apartmentId());
                query.setLong(3, user.id());
                try (var rows = query.executeQuery()) {
                    while (rows.next()) result.add(new Rating(rows.getLong(1), rows.getString(2), rows.getString(3),
                            rows.getObject(4, Integer.class), rows.getString(5)));
                }
            }
            return result;
        });
    }

    public void rate(AppUser user, long request, int stars, String comment) throws SQLException {
        transact(user, Role.RESIDENT, connection -> {
            change(connection, "Yêu cầu không thể đánh giá hoặc đã được đánh giá.", """
                    INSERT INTO maintenance_ratings(request_id, rated_by, stars, feedback)
                    SELECT id, ?, ?, ? FROM resident_requests WHERE id = ? AND apartment_id = ?
                      AND created_by = ? AND category = 'MAINTENANCE' AND status = 'RESOLVED' FOR UPDATE
                    """, user.id(), stars, comment, request, user.apartmentId(), user.id());
            return null;
        });
    }

    public List<Guest> guests(AppUser user) throws SQLException {
        return transact(user, user.role(), connection -> {
            var result = new ArrayList<Guest>();
            try (var query = connection.prepareStatement("""
                    SELECT g.id, a.code, g.guest_name, g.arrival, g.departure, g.status
                    FROM overnight_guests g JOIN apartments a ON a.id = g.apartment_id
                    WHERE ? OR (g.registered_by = ? AND g.apartment_id = ?)
                    ORDER BY g.status = 'PENDING' DESC, g.arrival DESC, g.id DESC
                    """)) {
                query.setBoolean(1, user.role() == Role.ADMIN);
                query.setLong(2, user.id());
                query.setObject(3, user.apartmentId());
                try (var rows = query.executeQuery()) {
                    while (rows.next()) result.add(new Guest(rows.getLong(1), rows.getString(2), rows.getString(3),
                            rows.getObject(4, LocalDate.class), rows.getObject(5, LocalDate.class), rows.getString(6)));
                }
            }
            return result;
        });
    }

    public void registerGuest(AppUser user, String name, LocalDate arrival, LocalDate departure) throws SQLException {
        transact(user, Role.RESIDENT, connection -> {
            change(connection, "Không thể đăng ký khách.", """
                    INSERT INTO overnight_guests(apartment_id, registered_by, guest_name, arrival, departure)
                    VALUES (?, ?, ?, ?, ?)
                    """, user.apartmentId(), user.id(), name, arrival, departure);
            return null;
        });
    }

    public void reviewGuest(AppUser user, long id, boolean approve) throws SQLException {
        transact(user, Role.ADMIN, connection -> {
            change(connection, "Đăng ký không còn chờ duyệt.", """
                    UPDATE overnight_guests SET status = ?, reviewed_by = ?, reviewed_at = CURRENT_TIMESTAMP
                    WHERE id = ? AND status = 'PENDING'
                    """, approve ? "APPROVED" : "REJECTED", user.id(), id);
            return null;
        });
    }

    public List<Poll> polls(AppUser user) throws SQLException {
        return transact(user, user.role(), connection -> {
            var result = new ArrayList<Poll>();
            try (var query = connection.prepareStatement("""
                    SELECT p.id, p.question, p.closed_at IS NOT NULL, mine.apartment_id IS NOT NULL,
                           o.id, o.label, COUNT(v.apartment_id)
                    FROM community_polls p JOIN community_poll_options o ON o.poll_id = p.id
                    LEFT JOIN community_votes v ON v.poll_id = p.id AND v.option_id = o.id
                    LEFT JOIN community_votes mine ON mine.poll_id = p.id AND mine.apartment_id = ?
                    GROUP BY p.id, p.question, p.closed_at, mine.apartment_id, o.id, o.label
                    ORDER BY p.id DESC, o.id
                    """)) {
                query.setObject(1, user.apartmentId());
                try (var rows = query.executeQuery()) {
                    while (rows.next()) {
                        long id = rows.getLong(1);
                        if (result.isEmpty() || result.getLast().id() != id) {
                            result.add(new Poll(id, rows.getString(2), rows.getBoolean(3), rows.getBoolean(4), new ArrayList<>()));
                        }
                        result.getLast().options().add(new Option(rows.getLong(5), rows.getString(6), rows.getLong(7)));
                    }
                }
            }
            return result;
        });
    }

    public void createPoll(AppUser user, String question, List<String> options) throws SQLException {
        transact(user, Role.ADMIN, connection -> {
            try (var poll = connection.prepareStatement("INSERT INTO community_polls(question, created_by) VALUES (?, ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                poll.setString(1, question);
                poll.setLong(2, user.id());
                poll.executeUpdate();
                try (var keys = poll.getGeneratedKeys()) {
                    if (!keys.next()) throw new SQLException("Không tạo được cuộc bỏ phiếu.");
                    for (var label : options) change(connection, "Không thể thêm phương án.",
                            "INSERT INTO community_poll_options(poll_id, label) VALUES (?, ?)", keys.getLong(1), label);
                }
            }
            return null;
        });
    }

    public void closePoll(AppUser user, long id) throws SQLException {
        transact(user, Role.ADMIN, connection -> {
            change(connection, "Cuộc bỏ phiếu không còn mở.", """
                    UPDATE community_polls SET closed_at = CURRENT_TIMESTAMP, closed_by = ?
                    WHERE id = ? AND closed_at IS NULL
                    """, user.id(), id);
            return null;
        });
    }

    public void vote(AppUser user, long poll, long option) throws SQLException {
        transact(user, Role.RESIDENT, connection -> {
            // Lock the poll against closure while checking the option and recording the vote.
            change(connection, "Cuộc bỏ phiếu đã đóng, phương án không hợp lệ hoặc căn hộ đã bỏ phiếu.", """
                    INSERT INTO community_votes(poll_id, apartment_id, option_id)
                    SELECT p.id, ?, o.id FROM community_polls p JOIN community_poll_options o ON o.poll_id = p.id
                    WHERE p.id = ? AND p.closed_at IS NULL AND o.id = ? FOR UPDATE
                    """, user.apartmentId(), poll, option);
            return null;
        });
    }

    private static void change(Connection connection, String message, String sql, Object... args) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
            if (statement.executeUpdate() != 1) throw new IllegalStateException(message);
        } catch (SQLException error) {
            if (error.getErrorCode() == 1062) throw new IllegalStateException(message);
            throw error;
        }
    }
}
