package com.bluemoon.dao;

import com.bluemoon.config.Database;

import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;
import java.util.function.Supplier;

public final class RecoveryRepository {
    private static final String ELIGIBLE_ACCOUNT = """
            FROM account_recovery r
            JOIN app_users u ON u.id = r.user_id AND u.phone = r.verified_phone
            JOIN residents p ON p.id = r.resident_id AND p.national_id = r.verified_national_id
                AND p.apartment_id = u.apartment_id AND p.move_out_date IS NULL
            WHERE u.active = TRUE AND u.role = 'RESIDENT'
            """;
    private static final String NEW_CODE_ALLOWED = "(requested_at IS NULL OR requested_at <= CURRENT_TIMESTAMP - INTERVAL 5 MINUTE)";
    private final Database database;

    public RecoveryRepository(Database database) {
        this.database = database;
    }

    void enroll(long userId, String nationalId, String phone) throws SQLException {
        inTransaction(connection -> {
            lockUser(connection, userId);
            String query = """
                    SELECT p.id FROM app_users u JOIN residents p ON p.apartment_id = u.apartment_id
                    JOIN apartments a ON a.id = p.apartment_id AND a.active
                    LEFT JOIN household_accounts h ON h.user_id = u.id
                    WHERE u.id = ? AND u.active = TRUE AND u.role = 'RESIDENT' AND u.phone = ? AND p.active_national_id = ?
                        AND p.move_in_date <= CURRENT_DATE AND (h.user_id IS NULL OR h.current_resident_id = p.id)
                    FOR UPDATE
                    """;
            Long residentId = findId(connection, query, userId, phone, nationalId);
            if (residentId == null) {
                throw new IllegalArgumentException("CCCD và số điện thoại phải khớp với hồ sơ cư dân và tài khoản đang hoạt động.");
            }
            execute(connection, "DELETE FROM account_recovery WHERE user_id = ?", userId);
            try {
                if (findId(connection, "SELECT user_id FROM household_accounts WHERE user_id = ? FOR UPDATE", userId) == null) {
                    execute(connection, "INSERT INTO household_accounts(user_id, resident_id) VALUES (?, ?)", userId, residentId);
                }
                execute(connection, """
                        INSERT INTO account_recovery(user_id, resident_id, verified_national_id, verified_phone)
                        VALUES (?, ?, ?, ?)
                        """, userId, residentId, nationalId, phone);
            } catch (SQLException exception) {
                if (exception.getErrorCode() == 1062) {
                    throw new IllegalArgumentException("Hồ sơ cư dân đã được xác minh cho tài khoản khác.", exception);
                }
                throw exception;
            }
            return null;
        });
    }

    void revoke(long userId) throws SQLException {
        inTransaction(connection -> {
            lockUser(connection, userId);
            execute(connection, "DELETE FROM account_recovery WHERE user_id = ?", userId);
            return null;
        });
    }

    public boolean issue(String nationalId, String phone, UUID challengeId, byte[] mac) throws SQLException {
        return inTransaction(connection -> {
            String matching = " AND r.verified_national_id = ? AND r.verified_phone = ?";
            Long userId = findId(connection, "SELECT r.user_id " + ELIGIBLE_ACCOUNT + matching, nationalId, phone);
            if (userId == null) return false;
            lockUser(connection, userId);
            if (findId(connection, "SELECT r.user_id " + ELIGIBLE_ACCOUNT + matching
                    + " AND r.user_id = ? FOR UPDATE", nationalId, phone, userId) == null) return false;
            return execute(connection, """
                    UPDATE account_recovery SET challenge_id = ?, otp_mac = ?, requested_at = CURRENT_TIMESTAMP,
                        failed_attempts = 0 WHERE user_id = ? AND
                    """ + NEW_CODE_ALLOWED, challengeId.toString(), mac, userId) == 1;
        });
    }

    public boolean consume(UUID challengeId, byte[] mac, Supplier<String> passwordHash) throws SQLException {
        return inTransaction(connection -> {
            String id = challengeId.toString();
            Long userId = findId(connection, "SELECT user_id FROM account_recovery WHERE challenge_id = ?", id);
            if (userId == null) return false;
            lockUser(connection, userId);
            String query = "SELECT r.otp_mac " + ELIGIBLE_ACCOUNT + """
                     AND r.user_id = ? AND r.challenge_id = ? AND r.failed_attempts < 5
                     AND r.requested_at > CURRENT_TIMESTAMP - INTERVAL 5 MINUTE
                     FOR UPDATE
                    """;
            byte[] expected;
            try (var statement = prepare(connection, query, userId, id); var result = statement.executeQuery()) {
                if (!result.next()) return false;
                expected = result.getBytes(1);
            }
            if (!MessageDigest.isEqual(expected, mac)) {
                execute(connection, "UPDATE account_recovery SET failed_attempts = failed_attempts + 1 WHERE user_id = ?", userId);
                return false;
            }
            AppRepository.recordPasswordReset(connection, userId, passwordHash.get(), null);
            return true;
        });
    }

    private static void lockUser(Connection connection, long userId) throws SQLException {
        findId(connection, "SELECT id FROM app_users WHERE id = ? FOR UPDATE", userId);
    }

    private static Long findId(Connection connection, String sql, Object... values) throws SQLException {
        try (var statement = prepare(connection, sql, values); var result = statement.executeQuery()) {
            return result.next() ? result.getLong(1) : null;
        }
    }

    private static int execute(Connection connection, String sql, Object... values) throws SQLException {
        try (var statement = prepare(connection, sql, values)) {
            return statement.executeUpdate();
        }
    }

    private static PreparedStatement prepare(Connection connection, String sql, Object... values) throws SQLException {
        PreparedStatement statement = connection.prepareStatement(sql);
        try {
            for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
            return statement;
        } catch (SQLException exception) {
            statement.close();
            throw exception;
        }
    }

    private <T> T inTransaction(Transaction<T> action) throws SQLException {
        try (var connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                T result = action.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    @FunctionalInterface
    private interface Transaction<T> {
        T run(Connection connection) throws SQLException;
    }
}
