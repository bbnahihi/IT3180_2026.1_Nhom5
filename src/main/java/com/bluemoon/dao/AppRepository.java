package com.bluemoon.dao;

import com.bluemoon.config.Database;
import com.bluemoon.model.AnnualFeeEntry;
import com.bluemoon.model.Domain.*;
import com.bluemoon.model.PaymentCorrection;
import com.bluemoon.service.BillingRules;
import com.bluemoon.service.CollectionService.DebtAge;
import com.bluemoon.service.CollectionService.DebtFilter;
import com.bluemoon.service.CollectionService.DebtPage;
import com.bluemoon.service.CollectionService.DebtSummary;
import com.bluemoon.service.HouseholdHeadExistsException;
import com.bluemoon.service.ResidentService.DirectoryFilter;
import com.bluemoon.service.ResidentService.DirectoryPage;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

public final class AppRepository {
    private final Database database;

    public AppRepository(Database database) {
        this.database = database;
    }

    public boolean hasUsers() throws SQLException {
        try (Connection connection = database.openConnection();
             Statement query = connection.createStatement();
             ResultSet result = query.executeQuery("SELECT 1 FROM app_users LIMIT 1")) {
            return result.next();
        }
    }

    public AppUser createInitialAdmin(String username, String passwordHash, String displayName) throws SQLException {
        return createInitialAdmin(username, passwordHash, displayName, null, null);
    }

    public AppUser createInitialAdmin(String username, String passwordHash, String displayName,
                                      String email, String phone) throws SQLException {
        try (Connection connection = database.openConnection()) {
            try (PreparedStatement lock = connection.prepareStatement("SELECT GET_LOCK('bluemoon-first-admin', 10)")) {
                try (ResultSet result = lock.executeQuery()) {
                    if (!result.next() || result.getInt(1) != 1) {
                        throw new SQLException("Không thể khởi tạo tài khoản quản trị lúc này.");
                    }
                }
            }
            connection.setAutoCommit(false);
            try {
                if (hasUsers(connection)) throw new IllegalStateException("Database đã có tài khoản. Hãy đăng nhập.");
                long userId;
                try (PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO app_users(username, password_hash, display_name, email, phone, role) VALUES (?, ?, ?, ?, ?, 'ADMIN')",
                        Statement.RETURN_GENERATED_KEYS)) {
                    insert.setString(1, username);
                    insert.setString(2, passwordHash);
                    insert.setString(3, displayName);
                    insert.setString(4, email);
                    insert.setString(5, phone);
                    insert.executeUpdate();
                    try (ResultSet keys = insert.getGeneratedKeys()) {
                        if (!keys.next()) throw new SQLException("Không tạo được tài khoản quản trị.");
                        userId = keys.getLong(1);
                    }
                }
                try (PreparedStatement state = connection.prepareStatement(
                        "INSERT INTO account_login_state(user_id) VALUES (?)")) {
                    state.setLong(1, userId);
                    state.executeUpdate();
                }
                connection.commit();
                return new AppUser(userId, username, displayName, Role.ADMIN, null, email, phone,
                        new AccountSession(0, this::isCurrentSession));
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    private static boolean hasUsers(Connection connection) throws SQLException {
        try (Statement query = connection.createStatement();
             ResultSet result = query.executeQuery("SELECT 1 FROM app_users LIMIT 1 FOR UPDATE")) {
            return result.next();
        }
    }

    public LoginCredential findLoginCredential(String identifier) throws SQLException {
        return findLoginCredential("u.username = ? OR LOWER(u.email) = LOWER(?) OR u.phone = ?",
                identifier, identifier, identifier);
    }

    public LoginCredential findLoginCredential(long userId) throws SQLException {
        return findLoginCredential("u.id = ?", userId);
    }

    private static final String ACTIVE_ACCOUNT = """
            AND u.active AND (u.role <> 'RESIDENT' OR EXISTS (
                SELECT 1 FROM apartments a WHERE a.id = u.apartment_id AND a.active))
            AND NOT EXISTS (
                SELECT 1 FROM household_accounts h LEFT JOIN residents p ON p.id = h.current_resident_id
                    AND p.apartment_id = u.apartment_id AND p.move_out_date IS NULL AND p.move_in_date <= CURRENT_DATE
                WHERE h.user_id = u.id AND (p.id IS NULL OR u.role <> 'RESIDENT'))
            """;

    private LoginCredential findLoginCredential(String predicate, Object... parameters) throws SQLException {
        String sql = """
                SELECT u.id, u.username, u.display_name, u.email, u.phone, u.role, u.apartment_id, u.password_hash,
                       u.session_version, COALESCE(s.locked_until > CURRENT_TIMESTAMP, FALSE) AS login_locked
                FROM app_users u LEFT JOIN account_login_state s ON s.user_id = u.id
                WHERE (%s)
                """.formatted(predicate) + ACTIVE_ACCOUNT;
        try (Connection connection = database.openConnection(); PreparedStatement query = connection.prepareStatement(sql)) {
            for (int i = 0; i < parameters.length; i++) {
                query.setObject(i + 1, parameters[i]);
            }
            try (ResultSet result = query.executeQuery()) {
                if (!result.next()) return null;
                AppUser user = new AppUser(result.getLong("id"), result.getString("username"),
                        result.getString("display_name"), Role.valueOf(result.getString("role")),
                        (Long) result.getObject("apartment_id"), result.getString("email"), result.getString("phone"),
                        new AccountSession(result.getLong("session_version"), this::isCurrentSession));
                return new LoginCredential(user, result.getString("password_hash"), result.getBoolean("login_locked"));
            }
        }
    }

    private boolean isCurrentSession(AppUser user) throws SQLException {
        try (var connection = database.openConnection(); var query = connection.prepareStatement("""
                SELECT 1 FROM app_users u WHERE u.id = ? AND u.session_version = ?
                    AND u.role = ? AND u.apartment_id <=> ?
                """ + ACTIVE_ACCOUNT)) {
            query.setLong(1, user.id());
            query.setLong(2, user.session().version());
            query.setString(3, user.role().name());
            query.setObject(4, user.apartmentId(), Types.BIGINT);
            try (var result = query.executeQuery()) {
                return result.next();
            }
        }
    }

    public List<UserAccount> listUserAccounts() throws SQLException {
        String sql = """
                SELECT u.id, u.username, u.display_name, u.email, u.phone, u.role, u.active, u.apartment_id,
                       COALESCE(s.locked_until > CURRENT_TIMESTAMP, FALSE) AS login_locked,
                       COALESCE(u.active AND u.role = 'RESIDENT' AND u.phone = r.verified_phone AND p.id IS NOT NULL,
                           FALSE) AS recovery_verified
                FROM app_users u LEFT JOIN account_login_state s ON s.user_id = u.id
                LEFT JOIN account_recovery r ON r.user_id = u.id
                LEFT JOIN residents p ON p.id = r.resident_id AND p.apartment_id = u.apartment_id
                    AND p.active_national_id = r.verified_national_id
                ORDER BY u.display_name, u.username
                """;
        List<UserAccount> users = new ArrayList<>();
        try (Connection connection = database.openConnection(); Statement query = connection.createStatement();
             ResultSet result = query.executeQuery(sql)) {
            while (result.next()) users.add(new UserAccount(result.getLong("id"), result.getString("username"),
                    result.getString("display_name"), Role.valueOf(result.getString("role")),
                    result.getBoolean("active"), result.getBoolean("login_locked"),
                    result.getString("email"), result.getString("phone"), result.getBoolean("recovery_verified"),
                    result.getObject("apartment_id", Long.class)));
        }
        return users;
    }

    public void createUser(String username, String passwordHash, String displayName, Role role) throws SQLException {
        createUser(username, passwordHash, displayName, role, null, null, null);
    }

    public void createUser(String username, String passwordHash, String displayName, Role role,
                           Long apartmentId) throws SQLException {
        createUser(username, passwordHash, displayName, role, apartmentId, null, null);
    }

    public void createUser(String username, String passwordHash, String displayName, Role role,
                           Long apartmentId, String email, String phone) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                insertUser(connection, username, passwordHash, displayName, role, apartmentId, email, phone);
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    static long insertUser(Connection connection, String username, String hash, String name, Role role,
                           Long apartmentId, String email, String phone) throws SQLException {
        requireAccountApartment(connection, role, apartmentId);
        try (var insert = connection.prepareStatement("""
                INSERT INTO app_users(username, password_hash, display_name, email, phone, role, apartment_id)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, Statement.RETURN_GENERATED_KEYS)) {
            insert.setString(1, username);
            insert.setString(2, hash);
            insert.setString(3, name);
            insert.setString(4, email);
            insert.setString(5, phone);
            insert.setString(6, role.name());
            insert.setObject(7, apartmentId, Types.BIGINT);
            insert.executeUpdate();
            try (var keys = insert.getGeneratedKeys()) {
                if (!keys.next()) throw new SQLException("Không tạo được tài khoản.");
                long id = keys.getLong(1);
                executeAccountUpdate(connection, "INSERT INTO account_login_state(user_id) VALUES (?)", id);
                return id;
            }
        }
    }

    public void setUserActive(AppUser administrator, long userId, boolean active) throws SQLException {
        manageAccount(administrator, userId, connection -> {
            if (active) {
                try (var query = connection.prepareStatement("""
                        SELECT role, apartment_id FROM app_users WHERE id = ? AND NOT EXISTS (
                            SELECT 1 FROM household_accounts h WHERE h.user_id = app_users.id AND h.revoked_at IS NOT NULL)
                        """)) {
                    query.setLong(1, userId);
                    try (var result = query.executeQuery()) {
                        if (!result.next()) throw new IllegalArgumentException("Tài khoản đã bị thu hồi quyền cư trú.");
                        requireAccountApartment(connection, Role.valueOf(result.getString(1)), result.getObject(2, Long.class));
                    }
                }
            }
            executeAccountUpdate(connection, """
                    UPDATE app_users SET session_version = session_version + (active <> ?), active = ? WHERE id = ?
                    """, active, active, userId);
            if (active) {
                executeAccountUpdate(connection, """
                        UPDATE account_login_state SET failed_attempts = 0, locked_until = NULL WHERE user_id = ?
                        """, userId);
            } else {
                executeAccountUpdate(connection, """
                        UPDATE account_recovery SET challenge_id = NULL, otp_mac = NULL WHERE user_id = ?
                        """, userId);
            }
        });
    }

    private static void requireAccountApartment(Connection connection, Role role, Long apartmentId) throws SQLException {
        if ((role == Role.RESIDENT) != (apartmentId != null)) {
            throw new IllegalArgumentException("Chỉ tài khoản cư dân phải gắn với một căn hộ.");
        }
        if (apartmentId == null) return;
        try (var query = connection.prepareStatement("SELECT id FROM apartments WHERE id = ? AND active FOR SHARE")) {
            query.setLong(1, apartmentId);
            try (var result = query.executeQuery()) {
                if (!result.next()) throw new IllegalArgumentException("Chọn một căn hộ đang hoạt động.");
            }
        }
    }

    public void changeUserRole(AppUser administrator, long userId, Role role, Long apartmentId) throws SQLException {
        manageAccount(administrator, userId, connection -> {
            requireAccountApartment(connection, role, apartmentId);
            int changed = executeAccountUpdate(connection, """
                    UPDATE app_users SET role = ?, apartment_id = ?, session_version = session_version + 1
                    WHERE id = ? AND (role <> ? OR NOT (apartment_id <=> ?))
                    """, role.name(), apartmentId, userId, role.name(), apartmentId);
            if (changed > 0) {
                try (var query = connection.prepareStatement("SELECT 1 FROM household_accounts WHERE user_id = ? FOR UPDATE")) {
                    query.setLong(1, userId);
                    try (var row = query.executeQuery()) {
                        if (row.next()) throw new IllegalArgumentException("Không thể đổi vai trò hoặc căn hộ của tài khoản đã liên kết nhân khẩu.");
                    }
                }
                executeAccountUpdate(connection, "DELETE FROM account_recovery WHERE user_id = ?", userId);
            }
        });
    }

    public void resetPassword(AppUser administrator, long userId, String passwordHash) throws SQLException {
        manageAccount(administrator, userId, connection ->
                recordPasswordReset(connection, userId, passwordHash, administrator.username()));
    }

    static void recordPasswordReset(Connection connection, long userId, String passwordHash,
                                    String administrator) throws SQLException {
        updatePassword(connection, userId, passwordHash);
        executeAccountUpdate(connection, "UPDATE app_users SET session_version = session_version + 1 WHERE id = ?", userId);
        executeAccountUpdate(connection, """
                INSERT INTO password_reset_events (user_id, administrator_username) VALUES (?, ?)
                """, userId, administrator);
    }

    public List<PasswordResetEvent> listPasswordResets(long userId) throws SQLException {
        List<PasswordResetEvent> history = new ArrayList<>();
        try (var connection = database.openConnection(); var query = connection.prepareStatement("""
                SELECT reset_at, administrator_username FROM password_reset_events WHERE user_id = ? ORDER BY id DESC
                """)) {
            query.setLong(1, userId);
            try (var result = query.executeQuery()) {
                while (result.next()) {
                    history.add(new PasswordResetEvent(result.getObject(1, LocalDateTime.class), result.getString(2)));
                }
            }
        }
        return history;
    }

    private void manageAccount(AppUser administrator, long userId, AccountUpdate action) throws SQLException {
        if (administrator.id() == userId) throw new IllegalArgumentException("Chọn một tài khoản khác.");
        try (var connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                boolean authorized = false;
                boolean targetExists = false;
                try (var query = connection.prepareStatement("""
                        SELECT id, role, active, session_version FROM app_users WHERE id IN (?, ?) ORDER BY id FOR UPDATE
                        """)) {
                    query.setLong(1, administrator.id());
                    query.setLong(2, userId);
                    try (var result = query.executeQuery()) {
                        while (result.next()) {
                            if (result.getLong("id") == userId) targetExists = true;
                            else authorized = result.getBoolean("active") && "ADMIN".equals(result.getString("role"))
                                    && administrator.session().version() == result.getLong("session_version");
                        }
                    }
                }
                if (!authorized) throw new SecurityException("Phiên quản trị đã hết hiệu lực. Vui lòng đăng nhập lại.");
                if (!targetExists) throw new IllegalArgumentException("Tài khoản không tồn tại.");
                action.run(connection);
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    @FunctionalInterface
    private interface AccountUpdate {
        void run(Connection connection) throws SQLException;
    }

    static int executeAccountUpdate(Connection connection, String sql, Object... values) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
            return statement.executeUpdate();
        }
    }

    public void updatePassword(long userId, String passwordHash) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                updatePassword(connection, userId, passwordHash);
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    static void updatePassword(Connection connection, long userId, String passwordHash) throws SQLException {
        try (PreparedStatement update = connection.prepareStatement(
                "UPDATE app_users SET password_hash = ? WHERE id = ? AND active = TRUE")) {
            update.setString(1, passwordHash);
            update.setLong(2, userId);
            if (update.executeUpdate() != 1) throw new SQLException("Tài khoản không còn hoạt động.");
        }
        try (PreparedStatement reset = connection.prepareStatement(
                "UPDATE account_login_state SET failed_attempts = 0, locked_until = NULL WHERE user_id = ?")) {
            reset.setLong(1, userId);
            reset.executeUpdate();
        }
        try (PreparedStatement invalidate = connection.prepareStatement(
                "UPDATE account_recovery SET challenge_id = NULL, otp_mac = NULL WHERE user_id = ?")) {
            invalidate.setLong(1, userId);
            invalidate.executeUpdate();
        }
    }

    public void verifyRecoveryPhone(long userId, String nationalId, String phone) throws SQLException {
        new RecoveryRepository(database).enroll(userId, nationalId, phone);
    }

    public void revokeRecoveryPhone(long userId) throws SQLException {
        new RecoveryRepository(database).revoke(userId);
    }

    public boolean recordLoginFailure(long userId) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement ensure = connection.prepareStatement(
                        "INSERT IGNORE INTO account_login_state(user_id) VALUES (?)")) {
                    ensure.setLong(1, userId);
                    ensure.executeUpdate();
                }
                int failures;
                boolean locked;
                try (PreparedStatement query = connection.prepareStatement(
                        "SELECT failed_attempts, COALESCE(locked_until > CURRENT_TIMESTAMP, FALSE) AS login_locked "
                                + "FROM account_login_state WHERE user_id = ? FOR UPDATE")) {
                    query.setLong(1, userId);
                    try (ResultSet result = query.executeQuery()) {
                        if (!result.next()) throw new SQLException("Không tải được trạng thái đăng nhập.");
                        failures = result.getInt("failed_attempts");
                        locked = result.getBoolean("login_locked");
                    }
                }
                if (locked) {
                    connection.commit();
                    return true;
                }
                boolean lockAccount = failures + 1 >= 5;
                String updateSql = lockAccount
                        ? "UPDATE account_login_state SET failed_attempts = 0, locked_until = DATE_ADD(CURRENT_TIMESTAMP, INTERVAL 5 MINUTE) WHERE user_id = ?"
                        : "UPDATE account_login_state SET failed_attempts = failed_attempts + 1 WHERE user_id = ?";
                try (PreparedStatement update = connection.prepareStatement(updateSql)) {
                    update.setLong(1, userId);
                    update.executeUpdate();
                }
                connection.commit();
                return lockAccount;
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    public void resetLoginFailures(long userId) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement update = connection.prepareStatement(
                     "UPDATE account_login_state SET failed_attempts = 0, locked_until = NULL WHERE user_id = ?")) {
            update.setLong(1, userId);
            update.executeUpdate();
        }
    }

    public String findPasswordHash(long userId) throws SQLException {
        try (Connection connection = database.openConnection();
             PreparedStatement query = connection.prepareStatement(
                     "SELECT password_hash FROM app_users WHERE id = ? AND active = TRUE")) {
            query.setLong(1, userId);
            try (ResultSet result = query.executeQuery()) {
                return result.next() ? result.getString(1) : null;
            }
        }
    }

    public List<Apartment> listApartments() throws SQLException {
        String sql = "SELECT id, code, household_code, area_m2, household_name, contact_phone, "
                + "move_in_date, occupancy_status, active, household_move_in_date, location FROM apartments ORDER BY code";
        List<Apartment> apartments = new ArrayList<>();
        try (Connection connection = database.openConnection(); Statement query = connection.createStatement();
             ResultSet result = query.executeQuery(sql)) {
            while (result.next()) apartments.add(readApartment(result));
        }
        return apartments;
    }

    public void saveApartment(Apartment apartment) throws SQLException {
        if (apartment.id() == null) {
            String sql = "INSERT INTO apartments(code, household_code, area_m2, household_name, contact_phone, "
                    + "move_in_date, occupancy_status, active, household_move_in_date, location) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NULLIF(?, ''))";
            try (Connection connection = database.openConnection(); PreparedStatement insert = connection.prepareStatement(sql)) {
                bindApartment(insert, apartment);
                insert.executeUpdate();
            }
            return;
        }
        // Older callers omit location (null); an explicit empty field clears it.
        String sql = "UPDATE apartments SET code = ?, household_code = ?, area_m2 = ?, household_name = ?, "
                + "contact_phone = ?, move_in_date = ?, occupancy_status = ?, active = ?, household_move_in_date = ?, "
                + "location = NULLIF(COALESCE(?, location), '') WHERE id = ?";
        try (Connection connection = database.openConnection(); PreparedStatement update = connection.prepareStatement(sql)) {
            connection.setAutoCommit(false);
            try {
                bindApartment(update, apartment);
                update.setLong(11, apartment.id());
                if (update.executeUpdate() != 1) throw new SQLException("Không tìm thấy căn hộ cần cập nhật.");
                if (!apartment.active()) revokeHouseholdAccess(connection, apartment.id());
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    private static void revokeHouseholdAccess(Connection connection, long apartmentId) throws SQLException {
        executeAccountUpdate(connection, """
                UPDATE app_users SET active = FALSE, session_version = session_version + 1
                WHERE apartment_id = ? AND role = 'RESIDENT' AND active = TRUE
                """, apartmentId);
        executeAccountUpdate(connection, """
                DELETE r FROM account_recovery r JOIN app_users u ON u.id = r.user_id
                WHERE u.apartment_id = ? AND u.role = 'RESIDENT'
                """, apartmentId);
    }

    public List<Vehicle> listVehicles() throws SQLException {
        String sql = """
                SELECT v.id, v.apartment_id, a.code AS apartment_code, a.household_name,
                       v.vehicle_type, v.license_plate, v.active,
                       COALESCE(v.registered_from, DATE(v.registered_at)) AS registered_from, v.stopped_on
                FROM vehicles v JOIN apartments a ON a.id = v.apartment_id
                ORDER BY v.active DESC, a.code, v.vehicle_type, v.license_plate
                """;
        List<Vehicle> vehicles = new ArrayList<>();
        try (Connection connection = database.openConnection(); Statement query = connection.createStatement();
             ResultSet result = query.executeQuery(sql)) {
            while (result.next()) vehicles.add(new Vehicle(result.getLong("id"), result.getLong("apartment_id"),
                    result.getString("apartment_code"), result.getString("household_name"),
                    VehicleType.valueOf(result.getString("vehicle_type")), result.getString("license_plate"),
                    result.getBoolean("active"), result.getObject("registered_from", LocalDate.class),
                    result.getObject("stopped_on", LocalDate.class)));
        }
        return vehicles;
    }

    public void registerVehicle(long apartmentId, VehicleType type, String licensePlate, long userId,
                                LocalDate start) throws SQLException {
        inPaymentTransaction(database, connection -> {
            try (var history = connection.prepareStatement("""
                    SELECT id FROM vehicles WHERE license_plate = ? AND (active OR stopped_on > ?) FOR UPDATE
                    """)) {
                history.setString(1, licensePlate);
                history.setObject(2, start);
                try (var rows = history.executeQuery()) {
                    if (rows.next()) throw new IllegalArgumentException("Biển số đã có đăng ký trùng thời gian.");
                }
            }
            try (var insert = connection.prepareStatement("""
                    INSERT INTO vehicles(apartment_id, vehicle_type, license_plate, registered_by, registered_from)
                    SELECT id, ?, ?, ?, ? FROM apartments WHERE id = ? AND active = TRUE
                    """)) {
                insert.setString(1, type.name());
                insert.setString(2, licensePlate);
                insert.setLong(3, userId);
                insert.setObject(4, start);
                insert.setLong(5, apartmentId);
                if (insert.executeUpdate() != 1) throw new IllegalArgumentException("Không tìm thấy căn hộ đang hoạt động.");
            }
            return null;
        });
    }

    public void deactivateVehicle(long vehicleId, LocalDate stop) throws SQLException {
        try (var connection = database.openConnection(); var update = connection.prepareStatement("""
                UPDATE vehicles SET active = FALSE, stopped_on = ?
                WHERE id = ? AND active AND COALESCE(registered_from, DATE(registered_at)) <= ?
                """)) {
            update.setObject(1, stop);
            update.setLong(2, vehicleId);
            update.setObject(3, stop);
            if (update.executeUpdate() != 1) throw new IllegalArgumentException(
                    "Xe đã ngừng đăng ký hoặc ngày ngừng trước ngày bắt đầu.");
        }
    }

    public List<UtilityBill> listUtilityBills() throws SQLException {
        String sql = """
                SELECT b.id, b.period_year, b.period_month, b.apartment_id, a.code AS apartment_code,
                       b.utility_type, b.amount, b.provider, b.reference,
                       EXISTS (SELECT 1 FROM billing_periods p
                               WHERE p.period_year = b.period_year AND p.period_month = b.period_month) AS issued
                FROM utility_bills b JOIN apartments a ON a.id = b.apartment_id
                ORDER BY b.period_year DESC, b.period_month DESC, a.code, b.utility_type
                """;
        List<UtilityBill> bills = new ArrayList<>();
        try (Connection connection = database.openConnection(); Statement query = connection.createStatement();
             ResultSet result = query.executeQuery(sql)) {
            while (result.next()) bills.add(new UtilityBill(result.getLong("id"), result.getInt("period_year"),
                    result.getInt("period_month"), result.getLong("apartment_id"), result.getString("apartment_code"),
                    UtilityType.valueOf(result.getString("utility_type")), result.getBigDecimal("amount"),
                    result.getString("provider"), result.getString("reference"), result.getBoolean("issued")));
        }
        return bills;
    }

    public void saveUtilityBill(UtilityBillInput bill, long userId) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                ensurePeriodUnissued(connection, bill.year(), bill.month());
                ensureUtilityFeeType(connection, bill.type());
                if (bill.id() == null) {
                    try (PreparedStatement apartment = connection.prepareStatement(
                            "SELECT 1 FROM apartments WHERE id = ? AND active = TRUE FOR UPDATE")) {
                        apartment.setLong(1, bill.apartmentId());
                        try (ResultSet result = apartment.executeQuery()) {
                            if (!result.next()) throw new SQLException("Không tìm thấy căn hộ đang hoạt động.");
                        }
                    }
                }
                if (bill.id() != null) {
                    try (PreparedStatement existing = connection.prepareStatement("""
                            SELECT 1 FROM utility_bills WHERE id = ? AND period_year = ? AND period_month = ?
                              AND apartment_id = ? AND utility_type = ? FOR UPDATE
                            """)) {
                        existing.setLong(1, bill.id());
                        existing.setInt(2, bill.year());
                        existing.setInt(3, bill.month());
                        existing.setLong(4, bill.apartmentId());
                        existing.setString(5, bill.type().name());
                        try (ResultSet result = existing.executeQuery()) {
                            if (!result.next()) throw new SQLException("Không tìm thấy hóa đơn cần cập nhật.");
                        }
                    }
                }
                String sql = bill.id() == null ? """
                        INSERT INTO utility_bills(period_year, period_month, apartment_id, utility_type, amount,
                                                  provider, reference, recorded_by)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        ON DUPLICATE KEY UPDATE amount = ?, provider = ?, reference = ?, recorded_by = ?
                        """ : """
                        UPDATE utility_bills SET amount = ?, provider = ?, reference = ?, recorded_by = ?,
                                                 updated_at = CURRENT_TIMESTAMP
                        WHERE id = ? AND period_year = ? AND period_month = ? AND apartment_id = ? AND utility_type = ?
                        """;
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    int index = 1;
                    if (bill.id() == null) {
                        statement.setInt(index++, bill.year());
                        statement.setInt(index++, bill.month());
                        statement.setLong(index++, bill.apartmentId());
                        statement.setString(index++, bill.type().name());
                    }
                    statement.setBigDecimal(index++, bill.amount());
                    statement.setString(index++, bill.provider());
                    setNullableString(statement, index++, bill.reference());
                    statement.setLong(index++, userId);
                    if (bill.id() == null) {
                        statement.setBigDecimal(index++, bill.amount());
                        statement.setString(index++, bill.provider());
                        setNullableString(statement, index++, bill.reference());
                        statement.setLong(index, userId);
                    } else {
                        statement.setLong(index++, bill.id());
                        statement.setInt(index++, bill.year());
                        statement.setInt(index++, bill.month());
                        statement.setLong(index++, bill.apartmentId());
                        statement.setString(index, bill.type().name());
                    }
                    statement.executeUpdate();
                }
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    private static void ensureUtilityFeeType(Connection connection, UtilityType type) throws SQLException {
        String name = switch (type) {
            case ELECTRICITY -> "Tiền điện";
            case WATER -> "Tiền nước";
            case INTERNET -> "Internet";
        };
        String code = "UTILITY_" + type.name();
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT IGNORE INTO fee_types(code, name, required, calculation_basis) "
                        + "VALUES (?, ?, FALSE, 'EXTERNAL_BILL')")) {
            insert.setString(1, code);
            insert.setString(2, name);
            if (insert.executeUpdate() == 1) return;
        }
        try (var query = connection.prepareStatement("""
                SELECT 1 FROM fee_types WHERE code = ? AND NOT required AND calculation_basis = 'EXTERNAL_BILL' FOR SHARE
                """)) {
            query.setString(1, code);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new IllegalArgumentException("Mã " + code + " đã được dùng cho khoản thu khác.");
            }
        }
    }

    public void deleteUtilityBill(long billId) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                int year;
                int month;
                try (PreparedStatement query = connection.prepareStatement(
                        "SELECT period_year, period_month FROM utility_bills WHERE id = ? FOR UPDATE")) {
                    query.setLong(1, billId);
                    try (ResultSet result = query.executeQuery()) {
                        if (!result.next()) throw new SQLException("Không tìm thấy hóa đơn cần xóa.");
                        year = result.getInt("period_year");
                        month = result.getInt("period_month");
                    }
                }
                ensurePeriodUnissued(connection, year, month);
                try (PreparedStatement delete = connection.prepareStatement("DELETE FROM utility_bills WHERE id = ?")) {
                    delete.setLong(1, billId);
                    if (delete.executeUpdate() != 1) throw new SQLException("Không tìm thấy hóa đơn cần xóa.");
                }
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    public List<ResidentRequest> listResidentRequests(Long apartmentId, Long creatorId) throws SQLException {
        String sql = """
                SELECT r.id, r.apartment_id, a.code AS apartment_code, r.reporter_name, r.category,
                       r.subject, r.description, r.status, r.handling_note, r.created_at, r.updated_at, r.revision,
                       CASE WHEN ? IS NULL THEN u.username END AS creator
                FROM resident_requests r JOIN apartments a ON a.id = r.apartment_id
                JOIN app_users u ON u.id = r.created_by
                WHERE ? IS NULL OR (r.apartment_id = ? AND r.created_by = ?)
                ORDER BY r.updated_at DESC, r.id DESC
                """;
        List<ResidentRequest> requests = new ArrayList<>();
        try (Connection connection = database.openConnection(); var query = connection.prepareStatement(sql)) {
            for (int i = 1; i <= 3; i++) query.setObject(i, apartmentId, Types.BIGINT);
            query.setObject(4, creatorId, Types.BIGINT);
            try (ResultSet result = query.executeQuery()) {
                while (result.next()) requests.add(new ResidentRequest(result.getLong("id"),
                        result.getLong("apartment_id"), result.getString("apartment_code"),
                        result.getString("reporter_name"), RequestCategory.valueOf(result.getString("category")),
                        result.getString("subject"), result.getString("description"),
                        RequestStatus.valueOf(result.getString("status")), result.getString("handling_note"),
                        result.getObject("created_at", LocalDateTime.class),
                        result.getObject("updated_at", LocalDateTime.class), result.getString("creator"),
                        result.getLong("revision")));
            }
        }
        return requests;
    }

    public void saveResidentRequest(ResidentRequestInput request, long userId) throws SQLException {
        String sql = request.id() == null ? """
                INSERT INTO resident_requests(apartment_id, reporter_name, category, subject, description,
                                              status, handling_note, created_by)
                SELECT a.id, IF(u.role = 'RESIDENT', u.display_name, ?), ?, ?, ?, ?, ?, u.id
                FROM apartments a JOIN app_users u ON u.id = ? AND u.active = TRUE
                WHERE a.id = ? AND a.active = TRUE
                  AND (u.role = 'ADMIN' OR (u.role = 'RESIDENT' AND u.apartment_id = a.id))
                """ : """
                UPDATE resident_requests
                SET reporter_name = ?, category = ?, subject = ?, description = ?, status = ?,
                    handling_note = ?, updated_at = CURRENT_TIMESTAMP, revision = revision + 1
                WHERE id = ? AND apartment_id = ? AND revision = ?
                """;
        try (Connection connection = database.openConnection(); PreparedStatement statement = connection.prepareStatement(sql)) {
            int index = 1;
            statement.setString(index++, request.reporterName());
            statement.setString(index++, request.category().name());
            statement.setString(index++, request.subject());
            statement.setString(index++, request.description());
            statement.setString(index++, request.status().name());
            setNullableString(statement, index++, request.handlingNote());
            if (request.id() == null) {
                statement.setLong(index++, userId);
                statement.setLong(index, request.apartmentId());
            } else {
                statement.setLong(index++, request.id());
                statement.setLong(index++, request.apartmentId());
                statement.setLong(index, request.revision());
            }
            if (statement.executeUpdate() != 1) {
                throw new IllegalArgumentException(request.id() == null
                        ? "Không tìm thấy căn hộ đang hoạt động."
                        : "Yêu cầu đã được cập nhật hoặc không còn tồn tại. Hãy tải lại danh sách trước khi sửa.");
            }
        }
    }

    private static void ensurePeriodUnissued(Connection connection, int year, int month) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT id FROM billing_periods WHERE period_year = ? AND period_month = ? FOR UPDATE")) {
            query.setInt(1, year);
            query.setInt(2, month);
            try (ResultSet result = query.executeQuery()) {
                if (result.next()) throw new SQLException("Kỳ thu này đã phát hành; hóa đơn không thể thay đổi.");
            }
        }
    }

    private static void bindApartment(PreparedStatement statement, Apartment apartment) throws SQLException {
        statement.setString(1, apartment.code());
        statement.setString(2, apartment.householdCode());
        statement.setBigDecimal(3, apartment.areaM2());
        statement.setString(4, apartment.householdName());
        statement.setString(5, apartment.contactPhone());
        statement.setDate(6, Date.valueOf(apartment.moveInDate()));
        statement.setString(7, apartment.occupancyStatus().name());
        statement.setBoolean(8, apartment.active());
        statement.setObject(9, apartment.householdMoveInDate(), Types.DATE);
        statement.setString(10, apartment.location());
    }

    private static Apartment readApartment(ResultSet result) throws SQLException {
        return new Apartment(result.getLong("id"), result.getString("code"), result.getString("household_code"),
                result.getBigDecimal("area_m2"), result.getString("household_name"), result.getString("contact_phone"),
                result.getDate("move_in_date").toLocalDate(), OccupancyStatus.valueOf(result.getString("occupancy_status")),
                result.getBoolean("active"), result.getObject("household_move_in_date", LocalDate.class), result.getString("location"));
    }

    public List<Resident> listResidents(long apartmentId) throws SQLException {
        try (Connection connection = database.openConnection()) {
            return currentResidents(connection, apartmentId);
        }
    }

    public List<Resident> listPersonalResidents(long apartmentId, long userId) throws SQLException {
        try (Connection connection = database.openConnection()) {
            return currentResidents(connection, apartmentId, userId);
        }
    }

    private static List<Resident> currentResidents(Connection connection, long apartmentId) throws SQLException {
        return currentResidents(connection, apartmentId, null);
    }

    private static final String PERSONAL_ROSTER = """
            AND (r.id = (SELECT current_resident_id FROM household_accounts WHERE user_id = ?)
                OR (NOT EXISTS (SELECT 1 FROM household_accounts WHERE user_id = ?)
                    AND NOT EXISTS (SELECT 1 FROM household_handovers h WHERE h.apartment_id = r.apartment_id)))
            """;

    private static List<Resident> currentResidents(Connection connection, long apartmentId, Long userId) throws SQLException {
        String sql = """
                SELECT id, apartment_id, full_name, date_of_birth, gender, national_id, relationship,
                       move_in_date, move_out_date
                FROM residents r WHERE apartment_id = ? AND move_out_date IS NULL
                %s ORDER BY relationship = 'HEAD' DESC, full_name
                """.formatted(userId == null ? "" : PERSONAL_ROSTER);
        List<Resident> residents = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement(sql)) {
            query.setLong(1, apartmentId);
            if (userId != null) {
                query.setLong(2, userId);
                query.setLong(3, userId);
            }
            try (ResultSet result = query.executeQuery()) {
                while (result.next()) residents.add(readResident(result));
            }
        }
        return residents;
    }

    public record PageRequest(int index, int size) {
        public PageRequest {
            if (index < 0 || size < 1 || size > 100) throw new IllegalArgumentException("Trang không hợp lệ.");
        }
    }

    private static final int EXPORT_LIMIT = 10_000;
    private static final String FLOOR_SQL = """
            CASE WHEN code REGEXP '^[A-Z][0-9]{3,4}$'
                 THEN CAST(SUBSTRING(code, 2, CHAR_LENGTH(code) - 3) AS UNSIGNED) ELSE 0 END
            """;

    public record Page<T>(List<T> rows, long total) {}

    static String selectFiltered(String totals, String order, PageRequest page, boolean export,
                                         List<Object> params) {
        String rows = "SELECT * FROM filtered ORDER BY " + order;
        if (page == null) return export ? rows + " LIMIT " + (EXPORT_LIMIT + 1) : rows;
        params.add(page.size());
        params.add((long) page.index() * page.size());
        // Keep the totals even when concurrent edits leave the requested page empty.
        return "SELECT * FROM (SELECT " + totals + " FROM filtered) summary LEFT JOIN ("
                + rows + " LIMIT ? OFFSET ?) page_rows ON TRUE ORDER BY " + order;
    }

    private static void checkExportSize(boolean export, int size) {
        if (export && size > EXPORT_LIMIT) {
            throw new IllegalArgumentException("Chỉ xuất tối đa " + EXPORT_LIMIT + " dòng. Vui lòng thu hẹp bộ lọc.");
        }
    }

    public List<ResidentDirectoryEntry> listResidentDirectory(Long apartmentId, LocalDate asOf) throws SQLException {
        return listResidentDirectory(apartmentId, asOf, false);
    }

    public List<ResidentDirectoryEntry> listResidentDirectory(Long apartmentId, LocalDate asOf,
                                                              boolean includeDeparted) throws SQLException {
        return residentDirectory(apartmentId, new DirectoryFilter("", null, includeDeparted, asOf), null, false).rows();
    }

    public DirectoryPage residentDirectory(Long apartmentId, DirectoryFilter filter, PageRequest page, boolean export)
            throws SQLException {
        return residentDirectory(apartmentId, filter, page, export, null);
    }

    public DirectoryPage residentDirectory(Long apartmentId, DirectoryFilter filter, PageRequest page, boolean export,
                                           Long userId) throws SQLException {
        Date asOf = Date.valueOf(filter.asOf());
        List<Object> params = new ArrayList<>(List.of(asOf, asOf, asOf, filter.includeDeparted()));
        String sql = """
                WITH directory AS (
                SELECT a.id AS apartment_id, a.code, a.household_code, a.area_m2, a.household_name,
                       a.contact_phone, a.move_in_date AS apartment_move_in, a.occupancy_status, a.active,
                       a.household_move_in_date, a.location,
                       r.id AS resident_id, r.full_name, r.date_of_birth, r.gender, r.national_id,
                       r.relationship, r.move_in_date AS resident_move_in, r.move_out_date,
                       (SELECT c.status FROM residence_changes c
                        WHERE c.resident_id = r.id AND c.start_date <= ?
                          AND (c.end_date IS NULL OR c.end_date >= ?)
                          AND (r.move_out_date IS NULL OR r.move_out_date > ?)
                        ORDER BY c.start_date DESC, c.id DESC LIMIT 1) AS residence_status
                FROM apartments a LEFT JOIN residents r ON r.apartment_id = a.id
                    AND (? OR r.move_out_date IS NULL)
                """;
        if (userId != null) {
            sql += PERSONAL_ROSTER;
            params.add(userId);
            params.add(userId);
        }
        if (apartmentId != null) {
            sql += " WHERE a.id = ?";
            params.add(apartmentId);
        }
        sql += "), filtered AS (SELECT * FROM directory WHERE TRUE";
        if (export) sql += " AND resident_id IS NOT NULL";
        if (filter.status() != null) {
            sql += " AND residence_status = ?";
            params.add(filter.status().name());
        }
        String term = filter.normalizedTerm();
        if (!term.isEmpty()) {
            String literal = term.replace("!", "!!").replace("%", "!%").replace("_", "!_");
            String contains = "%" + literal + "%";
            sql += """
                     AND (code COLLATE utf8mb4_0900_ai_ci LIKE ? ESCAPE '!'
                       OR SUBSTRING(code, 2) COLLATE utf8mb4_0900_ai_ci LIKE ? ESCAPE '!'
                       OR household_code COLLATE utf8mb4_0900_ai_ci LIKE ? ESCAPE '!'
                       OR REPLACE(LOWER(location), 'đ', 'd') COLLATE utf8mb4_0900_ai_ci LIKE ? ESCAPE '!'
                       OR REPLACE(LOWER(household_name), 'đ', 'd') COLLATE utf8mb4_0900_ai_ci LIKE ? ESCAPE '!'
                       OR contact_phone LIKE ? ESCAPE '!'
                       OR REPLACE(LOWER(full_name), 'đ', 'd') COLLATE utf8mb4_0900_ai_ci LIKE ? ESCAPE '!'
                       OR national_id = ?
                    """;
            params.addAll(List.of(literal + "%", literal + "%", contains, contains, contains, contains, contains, filter.term()));
            if (term.matches("\\d{1,2}")) {
                sql += " OR " + FLOOR_SQL + " = ?";
                params.add(Integer.valueOf(term));
            }
            sql += ")";
        }
        sql += ") " + selectFiltered("COUNT(*) AS total_rows, COUNT(resident_id) AS residents_found",
                "code, move_out_date IS NOT NULL, relationship = 'HEAD' DESC, full_name, resident_id", page, export, params);
        List<ResidentDirectoryEntry> entries = new ArrayList<>();
        long total = 0, residents = 0;
        try (Connection connection = database.openConnection(); PreparedStatement query = connection.prepareStatement(sql)) {
            for (int i = 0; i < params.size(); i++) query.setObject(i + 1, params.get(i));
            try (ResultSet result = query.executeQuery()) {
                while (result.next()) {
                    if (page != null && entries.isEmpty()) {
                        total = result.getLong("total_rows");
                        residents = result.getLong("residents_found");
                        if (result.getObject("apartment_id") == null) break;
                    }
                    Apartment apartment = new Apartment(result.getLong("apartment_id"), result.getString("code"),
                            result.getString("household_code"), result.getBigDecimal("area_m2"),
                            result.getString("household_name"), result.getString("contact_phone"),
                            result.getDate("apartment_move_in").toLocalDate(),
                            OccupancyStatus.valueOf(result.getString("occupancy_status")), result.getBoolean("active"),
                            result.getObject("household_move_in_date", LocalDate.class), result.getString("location"));
                    long residentId = result.getLong("resident_id");
                    Resident resident = result.wasNull() ? null : new Resident(residentId, apartment.id(),
                            result.getString("full_name"), result.getDate("date_of_birth").toLocalDate(),
                            Gender.valueOf(result.getString("gender")), result.getString("national_id"),
                            HouseholdRelationship.valueOf(result.getString("relationship")),
                            result.getDate("resident_move_in").toLocalDate(),
                            result.getObject("move_out_date", LocalDate.class));
                    String status = result.getString("residence_status");
                    entries.add(new ResidentDirectoryEntry(apartment, resident,
                            status == null ? null : ResidenceStatus.valueOf(status)));
                }
            }
        }
        checkExportSize(export, entries.size());
        return new DirectoryPage(entries, total, residents);
    }

    public void saveResident(Resident resident, boolean replaceHead) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                lockResidentApartment(connection, resident.apartmentId());
                var household = currentResidents(connection, resident.apartmentId());
                var otherHead = household.stream().filter(value -> value.relationship() == HouseholdRelationship.HEAD
                        && !value.id().equals(resident.id())).findFirst().orElse(null);
                if (resident.relationship() != HouseholdRelationship.HEAD && otherHead == null) {
                    throw new IllegalArgumentException("Hộ đang có cư dân phải có đúng một chủ hộ.");
                }
                if (resident.relationship() == HouseholdRelationship.HEAD && otherHead != null && !replaceHead) {
                    throw new HouseholdHeadExistsException(otherHead.fullName());
                }
                if (otherHead != null && resident.relationship() == HouseholdRelationship.HEAD) {
                    try (PreparedStatement replace = connection.prepareStatement(
                            "UPDATE residents SET relationship = 'OTHER' WHERE id = ?")) {
                        replace.setLong(1, otherHead.id());
                        replace.executeUpdate();
                    }
                }
                if (resident.id() == null) {
                    try (PreparedStatement insert = connection.prepareStatement(
                            "INSERT INTO residents(apartment_id, full_name, date_of_birth, gender, national_id, relationship, move_in_date) "
                                    + "VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                        bindResident(insert, resident);
                        insert.executeUpdate();
                    }
                } else {
                    try (PreparedStatement update = connection.prepareStatement(
                            "UPDATE residents SET full_name = ?, date_of_birth = ?, gender = ?, national_id = ?, "
                                    + "relationship = ?, move_in_date = ? WHERE id = ? AND apartment_id = ? AND move_out_date IS NULL")) {
                        update.setString(1, resident.fullName());
                        update.setDate(2, Date.valueOf(resident.dateOfBirth()));
                        update.setString(3, resident.gender().name());
                        setNullableString(update, 4, resident.nationalId());
                        update.setString(5, resident.relationship().name());
                        update.setDate(6, Date.valueOf(resident.moveInDate()));
                        update.setLong(7, resident.id());
                        update.setLong(8, resident.apartmentId());
                        if (update.executeUpdate() != 1) throw new SQLException("Không tìm thấy nhân khẩu cần cập nhật.");
                    }
                }
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    public void recordResidentDeparture(long apartmentId, long residentId, LocalDate moveOutDate,
                                        Long replacementHeadId) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                lockResidentApartment(connection, apartmentId);
                var household = currentResidents(connection, apartmentId);
                var resident = household.stream().filter(value -> value.id() == residentId).findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("Nhân khẩu đã chuyển đi hoặc không thuộc căn hộ này."));
                if (moveOutDate.isBefore(resident.moveInDate())) {
                    throw new IllegalArgumentException("Ngày chuyển đi phải từ ngày chuyển đến trở đi.");
                }
                if (resident.relationship() == HouseholdRelationship.HEAD && household.size() > 1) {
                    boolean validReplacement = household.stream().anyMatch(value -> value.id() != residentId
                            && value.id().equals(replacementHeadId));
                    if (!validReplacement) {
                        throw new IllegalArgumentException("Chọn chủ hộ mới trong số nhân khẩu còn lại của căn hộ.");
                    }
                } else if (replacementHeadId != null) {
                    throw new IllegalArgumentException("Hồ sơ này không cần đổi chủ hộ.");
                }
                try (PreparedStatement update = connection.prepareStatement("UPDATE residents SET move_out_date = ? WHERE id = ?")) {
                    update.setDate(1, Date.valueOf(moveOutDate));
                    update.setLong(2, residentId);
                    update.executeUpdate();
                }
                executeAccountUpdate(connection, """
                        UPDATE household_accounts h JOIN app_users u ON u.id = h.user_id
                        LEFT JOIN account_recovery r ON r.user_id = h.user_id
                        SET h.revoked_at = CURRENT_TIMESTAMP, u.active = FALSE, u.session_version = u.session_version + 1,
                            r.challenge_id = NULL, r.otp_mac = NULL
                        WHERE h.current_resident_id = ?
                        """, residentId);
                if (household.size() == 1) revokeHouseholdAccess(connection, apartmentId);
                if (replacementHeadId != null) {
                    try (PreparedStatement update = connection.prepareStatement("UPDATE residents SET relationship = 'HEAD' WHERE id = ?")) {
                        update.setLong(1, replacementHeadId);
                        update.executeUpdate();
                    }
                }
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    private static void lockResidentApartment(Connection connection, long apartmentId) throws SQLException {
        try (PreparedStatement lock = connection.prepareStatement("SELECT id FROM apartments WHERE id = ? FOR UPDATE")) {
            lock.setLong(1, apartmentId);
            try (ResultSet result = lock.executeQuery()) {
                if (!result.next()) throw new IllegalArgumentException("Không tìm thấy căn hộ cần cập nhật.");
            }
        }
    }

    private static Resident readResident(ResultSet result) throws SQLException {
        Date birthDate = result.getDate("date_of_birth");
        Date moveInDate = result.getDate("move_in_date");
        return new Resident(result.getLong("id"), result.getLong("apartment_id"), result.getString("full_name"),
                birthDate.toLocalDate(), Gender.valueOf(result.getString("gender")), result.getString("national_id"),
                HouseholdRelationship.valueOf(result.getString("relationship")), moveInDate.toLocalDate(),
                result.getObject("move_out_date", LocalDate.class));
    }

    public List<ResidenceChange> listResidenceChanges() throws SQLException {
        String sql = """
                SELECT c.id, c.resident_id, r.full_name, a.code AS apartment_code, c.status,
                       c.start_date, c.end_date, c.reason, c.recorded_at, u.display_name
                FROM residence_changes c
                JOIN residents r ON r.id = c.resident_id
                JOIN apartments a ON a.id = r.apartment_id
                JOIN app_users u ON u.id = c.recorded_by
                ORDER BY c.start_date DESC, c.id DESC
                """;
        List<ResidenceChange> changes = new ArrayList<>();
        try (Connection connection = database.openConnection(); Statement query = connection.createStatement();
             ResultSet result = query.executeQuery(sql)) {
            while (result.next()) {
                Date endDate = result.getDate("end_date");
                changes.add(new ResidenceChange(result.getLong("id"), result.getLong("resident_id"),
                        result.getString("full_name"), result.getString("apartment_code"),
                        ResidenceStatus.valueOf(result.getString("status")),
                        result.getDate("start_date").toLocalDate(), endDate == null ? null : endDate.toLocalDate(),
                        result.getString("reason"), result.getObject("recorded_at", LocalDateTime.class),
                        result.getString("display_name")));
            }
        }
        return changes;
    }

    public void saveResidenceChange(long residentId, ResidenceStatus status, LocalDate startDate,
                                    LocalDate endDate, String reason, long recordedBy) throws SQLException {
        String sql = """
                INSERT INTO residence_changes(resident_id, status, start_date, end_date, reason, recorded_by)
                SELECT id, ?, ?, ?, ?, ? FROM residents WHERE id = ? AND move_out_date IS NULL
                """;
        try (Connection connection = database.openConnection(); PreparedStatement insert = connection.prepareStatement(sql)) {
            insert.setString(1, status.name());
            insert.setDate(2, Date.valueOf(startDate));
            insert.setObject(3, endDate, Types.DATE);
            insert.setString(4, reason);
            insert.setLong(5, recordedBy);
            insert.setLong(6, residentId);
            if (insert.executeUpdate() != 1) throw new IllegalArgumentException("Nhân khẩu đã chuyển đi hoặc không tồn tại.");
        }
    }

    private static void bindResident(PreparedStatement statement, Resident resident) throws SQLException {
        statement.setLong(1, resident.apartmentId());
        statement.setString(2, resident.fullName());
        statement.setDate(3, Date.valueOf(resident.dateOfBirth()));
        statement.setString(4, resident.gender().name());
        setNullableString(statement, 5, resident.nationalId());
        statement.setString(6, resident.relationship().name());
        statement.setDate(7, Date.valueOf(resident.moveInDate()));
    }

    private static void setNullableString(PreparedStatement statement, int index, String value) throws SQLException {
        if (value == null) statement.setNull(index, Types.VARCHAR);
        else statement.setString(index, value);
    }

    public List<FeeType> listFeeTypes() throws SQLException {
        String sql = """
                SELECT f.id, f.code, f.name, f.required, f.calculation_basis, f.active,
                       r.unit_price, r.effective_from
                FROM fee_types f
                LEFT JOIN fee_rates r ON r.id = (
                    SELECT r2.id FROM fee_rates r2 WHERE r2.fee_type_id = f.id
                    ORDER BY r2.effective_from DESC LIMIT 1)
                WHERE f.calculation_basis <> 'EXTERNAL_BILL'
                  AND (f.required OR f.calculation_basis = 'VOLUNTARY')
                  AND NOT EXISTS (SELECT 1 FROM contribution_campaigns c WHERE c.fee_type_id = f.id)
                ORDER BY f.name
                """;
        List<FeeType> fees = new ArrayList<>();
        try (Connection connection = database.openConnection(); Statement query = connection.createStatement();
             ResultSet result = query.executeQuery(sql)) {
            while (result.next()) {
                Date effective = result.getDate("effective_from");
                fees.add(new FeeType(result.getLong("id"), result.getString("code"),
                        result.getString("name"), result.getBoolean("required"),
                        CalculationBasis.valueOf(result.getString("calculation_basis")),
                        result.getBigDecimal("unit_price"), effective == null ? null : effective.toLocalDate(),
                        result.getBoolean("active")));
            }
        }
        return fees;
    }

    public List<ContributionFund> listContributionFunds() throws SQLException {
        String sql = """
                SELECT f.id, f.code, f.name, f.active, c.start_date, c.end_date
                FROM fee_types f LEFT JOIN contribution_campaigns c ON c.fee_type_id = f.id
                WHERE NOT f.required AND f.calculation_basis = 'VOLUNTARY'
                ORDER BY c.start_date DESC, f.name, f.id
                """;
        List<ContributionFund> funds = new ArrayList<>();
        try (Connection connection = database.openConnection(); Statement query = connection.createStatement();
             ResultSet result = query.executeQuery(sql)) {
            while (result.next()) funds.add(new ContributionFund(result.getLong("id"),
                    result.getString("code"), result.getString("name"), result.getBoolean("active"),
                    result.getObject("start_date", LocalDate.class), result.getObject("end_date", LocalDate.class)));
        }
        return funds;
    }

    public void createContributionCampaign(String code, String name, LocalDate startDate,
                                           LocalDate endDate, long userId) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                long feeId = insertFeeType(connection, code, name, false, CalculationBasis.VOLUNTARY);
                try (PreparedStatement campaign = connection.prepareStatement(
                        "INSERT INTO contribution_campaigns(fee_type_id, start_date, end_date, created_by) VALUES (?, ?, ?, ?)")) {
                    campaign.setLong(1, feeId);
                    campaign.setDate(2, Date.valueOf(startDate));
                    campaign.setDate(3, Date.valueOf(endDate));
                    campaign.setLong(4, userId);
                    campaign.executeUpdate();
                }
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    public void createFeeType(String code, String name, boolean required, CalculationBasis basis,
                              BigDecimal unitPrice, LocalDate effectiveFrom, long userId) throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setAutoCommit(false);
            try {
                long feeId = insertFeeType(connection, code, name, required, basis);
                if (required) insertRate(connection, feeId, unitPrice, effectiveFrom, userId);
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                connection.rollback();
                throw exception;
            }
        }
    }

    private static long insertFeeType(Connection connection, String code, String name, boolean required,
                                      CalculationBasis basis) throws SQLException {
        String sql = "INSERT INTO fee_types(code, name, required, calculation_basis) VALUES (?, ?, ?, ?)";
        try (PreparedStatement insert = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            insert.setString(1, code);
            insert.setString(2, name);
            insert.setBoolean(3, required);
            insert.setString(4, basis.name());
            insert.executeUpdate();
            try (ResultSet keys = insert.getGeneratedKeys()) {
                if (!keys.next()) throw new SQLException("Không tạo được loại khoản thu.");
                return keys.getLong(1);
            }
        }
    }

    public void addFeeRate(long feeId, BigDecimal unitPrice, LocalDate effectiveFrom, long userId) throws SQLException {
        inPaymentTransaction(database, connection -> {
            insertRate(connection, feeId, unitPrice, effectiveFrom, userId);
            return null;
        });
    }

    public void setFeeActive(long feeId, boolean active) throws SQLException {
        try (Connection connection = database.openConnection(); PreparedStatement update = connection.prepareStatement(
                "UPDATE fee_types SET active = ? WHERE id = ? AND (required OR calculation_basis = 'VOLUNTARY')")) {
            update.setBoolean(1, active);
            update.setLong(2, feeId);
            if (update.executeUpdate() != 1) throw new SQLException("Không tìm thấy khoản thu.");
        }
    }

    private static void insertRate(Connection connection, long feeId, BigDecimal unitPrice,
                                   LocalDate effectiveFrom, long userId) throws SQLException {
        PeriodLock.requireOpen(connection, effectiveFrom);
        String sql = "INSERT INTO fee_rates(fee_type_id, unit_price, effective_from, created_by) VALUES (?, ?, ?, ?)";
        try (PreparedStatement insert = connection.prepareStatement(sql)) {
            insert.setLong(1, feeId);
            insert.setBigDecimal(2, unitPrice);
            insert.setDate(3, Date.valueOf(effectiveFrom));
            insert.setLong(4, userId);
            insert.executeUpdate();
        }
    }

    public void changePeriodLock(long actor, BillingPeriod period, boolean close, boolean year, String reason) throws SQLException {
        inPaymentTransaction(database, connection -> {
            PeriodLock.change(connection, actor, period, close, year, reason);
            return null;
        });
    }

    public List<String> periodHistory(long periodId) throws SQLException {
        var events = new ArrayList<String>();
        try (var connection = database.openConnection(); var query = connection.prepareStatement("""
                SELECT e.changed_at, u.username, e.closed, e.reason FROM billing_period_events e
                JOIN app_users u ON u.id = e.changed_by WHERE e.billing_period_id = ? ORDER BY e.id DESC
                """)) {
            query.setLong(1, periodId);
            try (var rows = query.executeQuery()) {
                while (rows.next()) events.add("%1$td/%1$tm/%1$tY %1$tT · %2$s · %3$s%n%4$s".formatted(
                        rows.getObject(1, LocalDateTime.class), rows.getString(2), rows.getBoolean(3) ? "Chốt sổ" : "Mở lại", rows.getString(4)));
            }
        }
        return events;
    }

    public List<BillingPeriod> listBillingPeriods() throws SQLException {
        return listBillingPeriods(null);
    }

    public List<BillingPeriod> listBillingPeriods(Long apartmentId) throws SQLException {
        String sql = """
                SELECT p.id, p.period_year, p.period_month, p.issue_date, p.due_date, p.closed,
                       COUNT(c.id) AS charge_count, COALESCE(SUM(c.amount), 0) AS total_amount
                FROM billing_periods p LEFT JOIN charges c ON c.billing_period_id = p.id
                    AND (? IS NULL OR c.apartment_id = ?)
                GROUP BY p.id ORDER BY p.period_year DESC, p.period_month DESC
                """;
        List<BillingPeriod> periods = new ArrayList<>();
        try (Connection connection = database.openConnection(); PreparedStatement query = connection.prepareStatement(sql)) {
            query.setObject(1, apartmentId, Types.BIGINT);
            query.setObject(2, apartmentId, Types.BIGINT);
            try (ResultSet result = query.executeQuery()) {
                while (result.next()) periods.add(readPeriod(result));
            }
        }
        return periods;
    }

    public BillingPreview previewPeriod(LocalDate issueDate, LocalDate dueDate) throws SQLException {
        return inPaymentTransaction(database, Connection.TRANSACTION_REPEATABLE_READ, connection -> {
            try (var query = connection.prepareStatement(
                    "SELECT 1 FROM billing_periods WHERE period_year = ? AND period_month = ?")) {
                query.setInt(1, issueDate.getYear());
                query.setInt(2, issueDate.getMonthValue());
                try (var rows = query.executeQuery()) {
                    if (rows.next()) throw new IllegalArgumentException("Kỳ thu tháng %d/%d đã được phát hành."
                            .formatted(issueDate.getMonthValue(), issueDate.getYear()));
                }
            }
            var draft = draft(connection, issueDate, dueDate, null);
            return withInterest(draft.preview(), LateFeeRepository.previewAtIssue(connection, issueDate, dueDate, LateFeeRepository.today()));
        });
    }

    private static Draft draft(Connection connection, LocalDate issueDate, LocalDate dueDate, Long supplementId)
            throws SQLException {
        LocalDate firstDay = BillingRules.rateDate(issueDate.getYear(), issueDate.getMonthValue());
        String loadInputs = """
                WITH billing_window AS (SELECT CAST(? AS DATE) AS first_day, CAST(? AS DATE) AS next_month),
                registrations AS (
                    SELECT apartment_id, vehicle_type, license_plate,
                           DATEDIFF(IF(active, next_month, LEAST(stopped_on, next_month)),
                                    GREATEST(COALESCE(registered_from, DATE(registered_at)), first_day)) AS days_parked
                    FROM vehicles CROSS JOIN billing_window
                )
                SELECT a.id AS apartment_id, a.code, a.household_name, a.area_m2, a.household_move_in_date,
                       COALESCE(rc.resident_count, 0) AS resident_count,
                       COALESCE(vc.motorcycle_count, 0) AS motorcycle_count, COALESCE(vc.car_count, 0) AS car_count,
                       COALESCE(vc.motorcycle_days, 0) AS motorcycle_days, COALESCE(vc.car_days, 0) AS car_days,
                       f.id AS fee_id, f.code AS fee_code, f.calculation_basis, r.unit_price
                FROM apartments a CROSS JOIN fee_types f
                LEFT JOIN fee_rates r ON r.fee_type_id = f.id
                  AND r.effective_from = (SELECT MAX(r2.effective_from) FROM fee_rates r2
                                          WHERE r2.fee_type_id = f.id AND r2.effective_from <= ?)
                LEFT JOIN (SELECT apartment_id, COUNT(*) AS resident_count FROM residents WHERE move_out_date IS NULL GROUP BY apartment_id) rc
                  ON rc.apartment_id = a.id
                LEFT JOIN (SELECT apartment_id,
                                  COUNT(DISTINCT CASE WHEN vehicle_type = 'MOTORCYCLE' THEN license_plate END) AS motorcycle_count,
                                  COUNT(DISTINCT CASE WHEN vehicle_type = 'CAR' THEN license_plate END) AS car_count,
                                  SUM(IF(vehicle_type = 'MOTORCYCLE', days_parked, 0)) AS motorcycle_days,
                                  SUM(IF(vehicle_type = 'CAR', days_parked, 0)) AS car_days
                           FROM registrations WHERE days_parked > 0
                           GROUP BY apartment_id) vc ON vc.apartment_id = a.id
                WHERE a.active = TRUE AND f.active = TRUE AND f.required = TRUE
                  AND (a.household_move_in_date IS NULL OR a.household_move_in_date < ?)
                  AND (? IS NULL OR (a.household_move_in_date >= ? AND NOT EXISTS
                      (SELECT 1 FROM charges c WHERE c.billing_period_id = ? AND c.apartment_id = a.id)))
                ORDER BY a.code, f.name, f.id
                """;
        var inputs = new ArrayList<ChargeInput>();
        try (var query = connection.prepareStatement(loadInputs)) {
            query.setObject(1, firstDay);
            query.setObject(2, firstDay.plusMonths(1));
            query.setObject(3, firstDay);
            query.setObject(4, firstDay.plusMonths(1));
            query.setObject(5, supplementId, Types.BIGINT);
            query.setObject(6, firstDay);
            query.setObject(7, supplementId, Types.BIGINT);
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    var price = rows.getBigDecimal("unit_price");
                    if (price == null) throw new IllegalStateException("Thiếu đơn giá đầu kỳ cho khoản " + rows.getString("fee_code") + ".");
                    var basis = CalculationBasis.valueOf(rows.getString("calculation_basis"));
                    var moveIn = BillingRules.serviceProrationDate(rows.getString("fee_code"), basis, firstDay,
                            rows.getObject("household_move_in_date", LocalDate.class));
                    var area = rows.getBigDecimal("area_m2");
                    int residents = rows.getInt("resident_count");
                    int motorcycles = rows.getInt("motorcycle_count");
                    int cars = rows.getInt("car_count");
                    VehicleDays days = basis.isParking() ? new VehicleDays(rows.getInt(
                            basis == CalculationBasis.PER_CAR ? "car_days" : "motorcycle_days"), firstDay.lengthOfMonth()) : null;
                    var amount = days == null ? BillingRules.calculate(basis, area, price, residents, motorcycles, cars, moveIn)
                            : BillingRules.parkingFee(price, days);
                    var quantity = BillingRules.quantity(basis, area, residents, motorcycles, cars);
                    inputs.add(new ChargeInput(rows.getLong("apartment_id"), rows.getString("code"),
                            rows.getString("household_name"), rows.getLong("fee_id"), basis, quantity, price, amount, moveIn, days));
                }
            }
        }
        // Eligible homes come from the apartments, not from periodic fees: those can all be switched off.
        var homes = new java.util.HashSet<Long>();
        try (var query = connection.prepareStatement("""
                SELECT a.id FROM apartments a WHERE a.active = TRUE
                  AND (a.household_move_in_date IS NULL OR a.household_move_in_date < ?)
                  AND (? IS NULL OR (a.household_move_in_date >= ? AND NOT EXISTS
                      (SELECT 1 FROM charges c WHERE c.billing_period_id = ? AND c.apartment_id = a.id)))
                """)) {
            query.setObject(1, firstDay.plusMonths(1));
            query.setObject(2, supplementId, Types.BIGINT);
            query.setObject(3, firstDay);
            query.setObject(4, supplementId, Types.BIGINT);
            try (var rows = query.executeQuery()) {
                while (rows.next()) homes.add(rows.getLong(1));
            }
        }
        try (var query = connection.prepareStatement("""
                SELECT b.apartment_id, b.amount, b.utility_type, f.id AS fee_id, a.code, a.household_name
                FROM utility_bills b JOIN apartments a ON a.id = b.apartment_id
                LEFT JOIN fee_types f ON f.code = CONCAT('UTILITY_', b.utility_type)
                    AND NOT f.required AND f.calculation_basis = 'EXTERNAL_BILL'
                WHERE b.period_year = ? AND b.period_month = ? ORDER BY a.code, b.utility_type
                """)) {
            query.setInt(1, firstDay.getYear());
            query.setInt(2, firstDay.getMonthValue());
            try (var rows = query.executeQuery()) {
                while (rows.next()) {
                    long home = rows.getLong("apartment_id");
                    if (!homes.contains(home)) continue;
                    long fee = rows.getLong("fee_id");
                    if (rows.wasNull()) throw new IllegalStateException("Thiếu hoặc sai loại khoản thu cho hóa đơn UTILITY_"
                            + rows.getString("utility_type") + ".");
                    var amount = rows.getBigDecimal("amount");
                    inputs.add(new ChargeInput(home, rows.getString("code"), rows.getString("household_name"),
                            fee, CalculationBasis.EXTERNAL_BILL, BigDecimal.ONE, amount, amount, null, null));
                }
            }
        }
        if (inputs.isEmpty()) throw new IllegalStateException(supplementId == null
                ? "Cần có ít nhất một căn hộ đang hoạt động và một khoản thu bắt buộc hoặc hóa đơn tiện ích."
                : "Không có căn mới chuyển đến trong tháng cần phát hành bổ sung. Kiểm tra ngày hộ thực tế chuyển đến.");
        var total = inputs.stream().map(ChargeInput::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        var codes = inputs.stream().map(ChargeInput::apartmentCode).distinct().toList();
        String key = supplementId + "/" + issueDate + "/" + dueDate + "/" + inputs;
        String token = java.util.UUID.nameUUIDFromBytes(key.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        return new Draft(inputs, homes, new BillingPreview(inputs.size(), total, codes, token));
    }

    public BillingPeriod issuePeriod(int year, int month, LocalDate issueDate,
                                     LocalDate dueDate, long userId) throws SQLException {
        return issuePeriod(year, month, issueDate, dueDate, userId, null);
    }

    public BillingPeriod issuePeriod(int year, int month, LocalDate issueDate, LocalDate dueDate,
                                     long userId, String preview) throws SQLException {
        String addPeriod = "INSERT INTO billing_periods(period_year, period_month, issue_date, due_date, created_by) VALUES (?, ?, ?, ?, ?)";
        return inPaymentTransaction(database, Connection.TRANSACTION_REPEATABLE_READ, connection -> {
            // Payments lock the source charge before checking the payment month. Keep that order here.
            LocalDate today = LateFeeRepository.today();
            var policy = LateFeeRepository.lockForIssue(connection, issueDate, dueDate, today);
            long periodId;
            try (PreparedStatement insert = connection.prepareStatement(addPeriod, Statement.RETURN_GENERATED_KEYS)) {
                insert.setInt(1, year);
                insert.setInt(2, month);
                insert.setDate(3, Date.valueOf(issueDate));
                insert.setDate(4, Date.valueOf(dueDate));
                insert.setLong(5, userId);
                insert.executeUpdate();
                try (ResultSet keys = insert.getGeneratedKeys()) {
                    if (!keys.next()) throw new SQLException("Không tạo được kỳ thu.");
                    periodId = keys.getLong(1);
                }
            }

            var draft = draft(connection, issueDate, dueDate, null);
            insertCharges(connection, periodId, draft);
            var interest = LateFeeRepository.postAtIssue(connection, policy, today, periodId, userId);
            var actual = withInterest(draft.preview(), interest);
            if (preview != null) requireConfirmed(actual, preview);
            applyCredits(connection, periodId, year, month, draft.homes());
            return new BillingPeriod(periodId, year, month, issueDate, dueDate, actual.chargeCount(), actual.totalAmount());
        });
    }

    private static BillingPreview withInterest(BillingPreview base, List<com.bluemoon.service.LateFeeService.Preview> interest) {
        if (interest.isEmpty()) return base;
        var total = base.totalAmount();
        var key = new StringBuilder(base.token());
        for (var row : interest) {
            total = total.add(row.amount());
            key.append('/').append(row.source()).append('/').append(row.amount());
        }
        String token = java.util.UUID.nameUUIDFromBytes(key.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        return new BillingPreview(base.chargeCount() + interest.size(), total, base.apartments(), token);
    }

    private static void requireConfirmed(BillingPreview actual, String preview) {
        if (!actual.token().equals(preview)) {
            throw new IllegalStateException("Dữ liệu kỳ thu đã thay đổi. Hãy xem lại trước khi phát hành.");
        }
    }

    private static void insertCharges(Connection connection, long periodId, Draft draft) throws SQLException {
        String addCharge = """
                    INSERT INTO charges(billing_period_id, apartment_id, fee_type_id, calculation_basis_snapshot,
                                        quantity_snapshot, unit_price_snapshot, amount,
                                        apartment_code_snapshot, household_name_snapshot, service_move_in_date_snapshot,
                                        vehicle_days_snapshot)
                    VALUES
                    """;
        // Connector/J can send executeBatch as one round trip per charge. Bound each multi-row insert.
        int batchSize = 250;
        var inputs = draft.inputs();
        for (int start = 0; start < inputs.size(); start += batchSize) {
            var batch = inputs.subList(start, Math.min(start + batchSize, inputs.size()));
            String rows = String.join(",", java.util.Collections.nCopies(batch.size(), "(?,?,?,?,?,?,?,?,?,?,?)"));
            try (var insert = connection.prepareStatement(addCharge + rows)) {
                int i = 1;
                for (var input : batch) {
                    insert.setLong(i++, periodId);
                    insert.setLong(i++, input.apartmentId());
                    insert.setLong(i++, input.feeId());
                    insert.setString(i++, input.basis().name());
                    insert.setBigDecimal(i++, input.quantity());
                    insert.setBigDecimal(i++, input.unitPrice());
                    insert.setBigDecimal(i++, input.amount());
                    insert.setString(i++, input.apartmentCode());
                    insert.setString(i++, input.householdName());
                    insert.setObject(i++, input.prorationDate(), Types.DATE);
                    insert.setObject(i++, input.vehicleDays() == null ? null : input.vehicleDays().total(), Types.INTEGER);
                }
                insert.executeUpdate();
            }
        }
    }

    private static BillingPeriod lockOpenPeriod(Connection connection, long periodId, long actor) throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT p.*, 0 AS charge_count, 0 AS total_amount FROM billing_periods p
                JOIN app_users u ON u.id = ? AND u.active AND u.role = 'ACCOUNTANT'
                WHERE p.id = ? FOR UPDATE OF p FOR SHARE OF u
                """)) {
            query.setLong(1, actor);
            query.setLong(2, periodId);
            try (var rows = query.executeQuery()) {
                if (!rows.next()) throw new IllegalStateException("Không tìm thấy kỳ thu hoặc quyền kế toán đã thay đổi.");
                if (rows.getBoolean("closed")) throw new IllegalStateException("Kỳ thu đã chốt sổ.");
                return readPeriod(rows);
            }
        }
    }

    public BillingPreview supplementPeriod(long periodId, long actor, String confirmedPreview) throws SQLException {
        return inPaymentTransaction(database, Connection.TRANSACTION_REPEATABLE_READ, connection -> {
            var period = lockOpenPeriod(connection, periodId, actor);
            if (period.dueDate().isBefore(LocalDate.now(com.bluemoon.model.Domain.VIETNAM))) {
                throw new IllegalStateException("Kỳ thu đã quá hạn nộp. Không thể phát hành bổ sung.");
            }
            var draft = draft(connection, period.issueDate(), period.dueDate(), periodId);
            if (confirmedPreview != null) {
                requireConfirmed(draft.preview(), confirmedPreview);
                insertCharges(connection, periodId, draft);
                applyCredits(connection, periodId, period.year(), period.month(), draft.homes());
            }
            return draft.preview();
        });
    }

    public void deleteUnpaidPeriod(long periodId, long actor, long expectedCharges) throws SQLException {
        inPaymentTransaction(database, connection -> {
            lockOpenPeriod(connection, periodId, actor);
            // Restrictive foreign keys keep payments, credit applications and the audit trail intact.
            try (var charges = connection.prepareStatement("DELETE FROM charges WHERE billing_period_id = ?");
                 var period = connection.prepareStatement("DELETE FROM billing_periods WHERE id = ? AND NOT closed")) {
                charges.setLong(1, periodId);
                if (charges.executeUpdate() != expectedCharges) {
                    throw new IllegalStateException("Số khoản đã thay đổi. Hãy tải lại kỳ thu trước khi xóa.");
                }
                period.setLong(1, periodId);
                if (period.executeUpdate() != 1) throw new IllegalStateException("Kỳ thu đã thay đổi.");
            } catch (SQLException e) {
                if (e.getErrorCode() != 1451) throw e;
                throw new IllegalStateException("Không thể xóa kỳ đã có thanh toán, bù trừ, báo chuyển khoản, thông báo, lãi hoặc lịch sử chốt sổ.", e);
            }
            return null;
        });
    }

    static final String EFFECTIVE_ALLOCATION = """
            (pm.applied_amount + COALESCE((SELECT SUM(pc.allocation_delta) FROM payment_corrections pc
                                           WHERE pc.payment_id = pm.id), 0))
            """.strip();

    static String chargePaidSql(String chargeId) {
        return """
                ((SELECT COALESCE(SUM(%s), 0) FROM payments pm WHERE pm.charge_id = %s)
                  + (SELECT COALESCE(SUM(ca.amount), 0) FROM credit_applications ca WHERE ca.charge_id = %s))
                """.formatted(EFFECTIVE_ALLOCATION, chargeId, chargeId).strip();
    }

    private static BigDecimal appliedToCharge(Connection connection, long chargeId) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement("SELECT " + chargePaidSql("?"))) {
            query.setLong(1, chargeId);
            query.setLong(2, chargeId);
            try (ResultSet result = query.executeQuery()) {
                result.next();
                return result.getBigDecimal(1);
            }
        }
    }

    private static void applyCredits(Connection connection, long periodId, int year, int month,
                                     java.util.Set<Long> newHomes) throws SQLException {
        var homes = newHomes.stream().sorted().toList();
        int batchSize = 500;
        for (int start = 0; start < homes.size(); start += batchSize) {
            var batch = homes.subList(start, Math.min(start + batchSize, homes.size()));
            String ids = String.join(",", java.util.Collections.nCopies(batch.size(), "?"));
            try (var credits = connection.prepareStatement("""
                    SELECT ac.id, ac.apartment_id, ac.remaining_amount FROM apartment_credits ac
                    JOIN payments pm ON pm.id = ac.source_payment_id
                    JOIN charges src ON src.id = pm.charge_id
                    JOIN billing_periods p ON p.id = src.billing_period_id
                    WHERE ac.apartment_id IN (%s) AND ac.remaining_amount > 0
                      AND (p.period_year < ? OR (p.period_year = ? AND p.period_month < ?))
                    ORDER BY ac.apartment_id, ac.id FOR UPDATE OF ac
                    """.formatted(ids));
                 var charges = connection.prepareStatement("""
                    SELECT id, apartment_id, amount FROM charges
                    WHERE apartment_id IN (%s) AND billing_period_id = ? AND amount > 0
                    ORDER BY apartment_id, id
                    """.formatted(ids))) {
                int i = 1;
                for (long home : batch) {
                    credits.setLong(i, home);
                    charges.setLong(i++, home);
                }
                charges.setLong(i, periodId);
                credits.setInt(i++, year);
                credits.setInt(i++, year);
                credits.setInt(i, month);
                try (var creditRows = credits.executeQuery()) {
                    if (!creditRows.next()) continue;
                    // Only newly inserted households are selected, so none of these charges has a payment yet.
                    try (var chargeRows = charges.executeQuery()) {
                        allocateCredits(connection, creditRows, chargeRows);
                    }
                }
            }
        }
    }

    // Both cursors are ordered by household then id. Carry unused credit only within that household.
    private static void allocateCredits(Connection connection, ResultSet credits, ResultSet charges) throws SQLException {
        try (var insert = connection.prepareStatement(
                     "INSERT INTO credit_applications(credit_id, charge_id, amount) VALUES (?, ?, ?)");
             var update = connection.prepareStatement(
                     "UPDATE apartment_credits SET remaining_amount = remaining_amount - ? WHERE id = ? AND remaining_amount >= ?")) {
            BigDecimal remaining = credits.getBigDecimal("remaining_amount");
            while (charges.next()) {
                long home = charges.getLong("apartment_id");
                BigDecimal balance = charges.getBigDecimal("amount");
                while (balance.signum() > 0) {
                    if (remaining.signum() == 0 || credits.getLong("apartment_id") < home) {
                        if (!credits.next()) return;
                        remaining = credits.getBigDecimal("remaining_amount");
                        continue;
                    }
                    if (credits.getLong("apartment_id") > home) break;
                    long creditId = credits.getLong("id");
                    BigDecimal applied = balance.min(remaining);
                    insert.setLong(1, creditId);
                    insert.setLong(2, charges.getLong("id"));
                    insert.setBigDecimal(3, applied);
                    insert.executeUpdate();
                    update.setBigDecimal(1, applied);
                    update.setLong(2, creditId);
                    update.setBigDecimal(3, applied);
                    if (update.executeUpdate() != 1) throw new SQLException("Không cập nhật được số dư nộp trước.");
                    balance = balance.subtract(applied);
                    remaining = remaining.subtract(applied);
                }
            }
        }
    }

    // Keep staff ledger snapshots intact. After handover never search or render former household names to residents.
    private static String householdSnapshot(Long apartmentId) {
        return apartmentId == null ? "c.household_name_snapshot" : """
                IF(EXISTS (SELECT 1 FROM household_handovers h WHERE h.apartment_id = c.apartment_id),
                   NULL, c.household_name_snapshot)
                """;
    }

    static VehicleDays vehicleDays(ResultSet row) throws SQLException {
        int days = row.getInt("vehicle_days_snapshot");
        // A null snapshot keeps the original monthly formula on pre-upgrade bills.
        return row.wasNull() ? null : new VehicleDays(days,
                YearMonth.of(row.getInt("period_year"), row.getInt("period_month")).lengthOfMonth());
    }

    public List<ChargeSummary> listCharges(Long periodId, String search) throws SQLException {
        return listCharges(periodId, search, null);
    }

    public List<ChargeSummary> listCharges(Long periodId, String search, Long apartmentId) throws SQLException {
        return chargePage(periodId, search, apartmentId, null).rows();
    }

    public Page<ChargeSummary> chargePage(Long periodId, String search, Long apartmentId, PageRequest page) throws SQLException {
        return chargePage(periodId, search, apartmentId, page, false, ChargeOrder.DEFAULT);
    }

    public record ChargeOrder(String field, boolean descending) {
        public static final ChargeOrder DEFAULT = new ChargeOrder("", false);

        String sql() {
            String direction = descending ? " DESC" : " ASC";
            String column = switch (field) {
                case "" -> "period_year DESC, period_month DESC, code, fee_name, id";
                case "apartment" -> "code";
                case "fee" -> "fee_name";
                case "period" -> "period_year" + direction + ", period_month";
                case "due" -> "due_date";
                case "amount" -> "amount";
                case "paid" -> "paid";
                case "balance" -> "(amount - paid)";
                case "status" -> "CASE WHEN paid >= amount THEN 2 WHEN paid > 0 THEN 1 ELSE 0 END";
                default -> throw new IllegalArgumentException("Cột sắp xếp không hợp lệ.");
            };
            return field.isEmpty() ? column : column + direction + ", id";
        }
    }

    public Page<ChargeSummary> chargePage(Long periodId, String search, Long apartmentId, PageRequest page,
                                           boolean outstandingOnly, ChargeOrder order) throws SQLException {
        String sql = """
                WITH matching_charges AS (
                SELECT c.id, c.billing_period_id, c.apartment_id, p.period_year, p.period_month,
                       COALESCE(c.apartment_code_snapshot, a.code) AS code,
                       COALESCE(%1$s, a.household_name) AS household_name, f.name AS fee_name,
                       CONCAT(LPAD(p.period_month, 2, '0'), '/', p.period_year) AS period_label,
                       c.calculation_basis_snapshot, c.quantity_snapshot, c.unit_price_snapshot,
                       c.amount, c.service_move_in_date_snapshot, c.vehicle_days_snapshot, p.due_date, %2$s AS paid
                FROM charges c
                JOIN apartments a ON a.id = c.apartment_id
                JOIN fee_types f ON f.id = c.fee_type_id
                JOIN billing_periods p ON p.id = c.billing_period_id
                WHERE (? IS NULL OR c.billing_period_id = ?)
                  AND (? IS NULL OR c.apartment_id = ?)
                  AND (? = '' OR a.code LIKE ? OR a.household_name LIKE ? OR f.name LIKE ?
                             OR c.apartment_code_snapshot LIKE ? OR %1$s LIKE ?
                             OR CONCAT('BM', c.id) = ? OR CONCAT(LPAD(p.period_month, 2, '0'), '/', p.period_year) LIKE ?)
                )
                , filtered AS (SELECT * FROM matching_charges %3$s)
                """.formatted(householdSnapshot(apartmentId), chargePaidSql("c.id"), outstandingOnly ? "WHERE amount > paid" : "");
        var params = new ArrayList<Object>();
        sql += selectFiltered("COUNT(*) AS total_rows", order.sql(), page, false, params);
        List<ChargeSummary> charges = new ArrayList<>();
        long total = 0;
        String term = search == null ? "" : search.strip();
        String pattern = "%" + term + "%";
        try (Connection connection = database.openConnection(); PreparedStatement query = connection.prepareStatement(sql)) {
            if (periodId == null) {
                query.setNull(1, java.sql.Types.BIGINT);
                query.setNull(2, java.sql.Types.BIGINT);
            } else {
                query.setLong(1, periodId);
                query.setLong(2, periodId);
            }
            query.setObject(3, apartmentId, java.sql.Types.BIGINT);
            query.setObject(4, apartmentId, java.sql.Types.BIGINT);
            query.setString(5, term);
            for (int index = 6; index <= 10; index++) query.setString(index, pattern);
            query.setString(11, term.toUpperCase(java.util.Locale.ROOT));
            query.setString(12, pattern);
            for (int i = 0; i < params.size(); i++) query.setObject(i + 13, params.get(i));
            try (ResultSet result = query.executeQuery()) {
                while (result.next()) {
                    if (page != null) {
                        total = result.getLong("total_rows");
                        if (result.getObject("id") == null) break;
                    }
                    BigDecimal amount = result.getBigDecimal("amount");
                    BigDecimal paid = result.getBigDecimal("paid");
                    charges.add(new ChargeSummary(result.getLong("id"), result.getLong("billing_period_id"),
                            result.getLong("apartment_id"), result.getString("code"), result.getString("household_name"),
                            result.getString("fee_name"),
                            result.getString("period_label"), CalculationBasis.valueOf(result.getString("calculation_basis_snapshot")),
                            result.getBigDecimal("quantity_snapshot"), result.getBigDecimal("unit_price_snapshot"),
                            amount, paid, amount.subtract(paid), BillingRules.status(amount, paid),
                            result.getDate("due_date").toLocalDate(), result.getObject("service_move_in_date_snapshot", LocalDate.class),
                            vehicleDays(result)));
                }
            }
        }
        return new Page<>(charges, page == null ? charges.size() : total);
    }

    public List<HouseholdDebt> listHouseholdDebts(long periodId) throws SQLException {
        return listHouseholdDebts(periodId, null);
    }

    public List<HouseholdDebt> listHouseholdDebts(Long periodId, Long apartmentId) throws SQLException {
        return householdDebts(apartmentId, new DebtFilter(periodId, null, null, null, "", DebtAge.ALL, null),
                null, false).rows();
    }

    public DebtPage householdDebts(Long apartmentId, DebtFilter filter, PageRequest page, boolean export)
            throws SQLException {
        List<Object> params = new ArrayList<>();
        String scope = "";
        if (filter.periodId() != null) {
            scope += " AND bp.id = ?";
            params.add(filter.periodId());
        }
        if (apartmentId != null) {
            scope += " AND a.id = ?";
            params.add(apartmentId);
        }
        String sql = """
                WITH charge_activity AS (
                    SELECT charge_id, SUM(paid) AS paid, MAX(CASE WHEN paid > 0 THEN last_paid END) AS last_paid
                    FROM (
                        SELECT pm.charge_id, %s AS paid, pm.paid_at AS last_paid FROM payments pm
                        UNION ALL
                        SELECT charge_id, amount, applied_at FROM credit_applications
                    ) activity GROUP BY charge_id
                ), credit_balances AS (
                    SELECT apartment_id, SUM(remaining_amount) AS credit_balance
                    FROM apartment_credits GROUP BY apartment_id
                ), resident_counts AS (
                    SELECT apartment_id, COUNT(*) AS resident_count FROM residents WHERE move_out_date IS NULL GROUP BY apartment_id
                ), debts AS (
                    SELECT a.id AS apartment_id, bp.id AS period_id,
                           COALESCE(MAX(c.apartment_code_snapshot), MAX(a.code)) AS code,
                           COALESCE(MAX(%s), MAX(a.household_name)) AS household_name,
                           bp.period_year, bp.period_month, bp.due_date,
                           MAX(a.area_m2) AS area_m2, MAX(COALESCE(r.resident_count, 0)) AS resident_count,
                           SUM(c.amount) AS total_due, SUM(COALESCE(p.paid, 0)) AS paid,
                           MAX(COALESCE(cr.credit_balance, 0)) AS credit_balance, MAX(p.last_paid) AS last_paid
                    FROM charges c
                    JOIN billing_periods bp ON bp.id = c.billing_period_id
                    JOIN apartments a ON a.id = c.apartment_id
                    LEFT JOIN charge_activity p ON p.charge_id = c.id
                    LEFT JOIN credit_balances cr ON cr.apartment_id = a.id
                    LEFT JOIN resident_counts r ON r.apartment_id = a.id
                    WHERE TRUE %s
                    GROUP BY bp.id, bp.period_year, bp.period_month, bp.due_date, a.id
                ), located AS (
                    SELECT debts.*, %s AS floor FROM debts
                ), filtered AS (SELECT * FROM located WHERE TRUE
                """.formatted(EFFECTIVE_ALLOCATION, householdSnapshot(apartmentId), scope, FLOOR_SQL);
        if (filter.apartmentSearch() != null && !filter.apartmentSearch().isBlank()) {
            sql += " AND (LOCATE(UPPER(?), UPPER(code)) > 0 OR LOCATE(UPPER(?), UPPER(household_name)) > 0)";
            params.add(filter.apartmentSearch().strip());
            params.add(filter.apartmentSearch().strip());
        }
        if (filter.floorFrom() != null) {
            sql += " AND floor >= ?";
            params.add(filter.floorFrom());
        }
        if (filter.floorTo() != null) {
            sql += " AND floor <= ?";
            params.add(filter.floorTo());
        }
        if (filter.status() != null) {
            sql += switch (filter.status()) {
                case NO_CHARGE -> " AND total_due = 0";
                case UNPAID -> " AND total_due > 0 AND paid = 0";
                case PARTIALLY_PAID -> " AND paid > 0 AND paid < total_due";
                case PAID -> " AND total_due > 0 AND paid = total_due";
            };
        }
        if (filter.age() == DebtAge.FOLLOW_UP) sql += " AND (total_due > paid OR credit_balance > 0)";
        else if (filter.age() != DebtAge.ALL) sql += " AND total_due > paid";
        if (filter.age() == DebtAge.OVERDUE || filter.age() == DebtAge.AGED) {
            sql += filter.age() == DebtAge.AGED ? " AND DATE_ADD(due_date, INTERVAL 3 MONTH) < ?" : " AND due_date < ?";
            params.add(Date.valueOf(filter.asOf()));
        }
        sql += ") " + selectFiltered("""
                COUNT(*) AS total_rows, COALESCE(SUM(total_due), 0) AS sum_due, COALESCE(SUM(paid), 0) AS sum_paid,
                COUNT(CASE WHEN total_due > 0 AND paid = total_due THEN 1 END) AS complete_rows,
                COUNT(CASE WHEN total_due > 0 THEN 1 END) AS billed_rows,
                COUNT(CASE WHEN total_due > paid THEN 1 END) AS outstanding_rows
                """, "period_year DESC, period_month DESC, code, apartment_id, period_id", page, export, params);
        List<HouseholdDebt> debts = new ArrayList<>();
        DebtSummary summary = DebtSummary.EMPTY;
        try (Connection connection = database.openConnection(); PreparedStatement query = connection.prepareStatement(sql)) {
            for (int i = 0; i < params.size(); i++) query.setObject(i + 1, params.get(i));
            try (ResultSet result = query.executeQuery()) {
                while (result.next()) {
                    if (page != null && debts.isEmpty()) {
                        summary = new DebtSummary(result.getLong("total_rows"), result.getBigDecimal("sum_due"),
                                result.getBigDecimal("sum_paid"), result.getLong("complete_rows"),
                                result.getLong("billed_rows"), result.getLong("outstanding_rows"));
                        if (result.getObject("apartment_id") == null) break;
                    }
                    BigDecimal totalDue = result.getBigDecimal("total_due");
                    BigDecimal paid = result.getBigDecimal("paid");
                    debts.add(new HouseholdDebt(result.getString("code"), result.getString("household_name"),
                            result.getInt("floor"), result.getBigDecimal("area_m2"), result.getInt("resident_count"),
                            totalDue, paid, totalDue.subtract(paid), result.getBigDecimal("credit_balance"),
                            BillingRules.status(totalDue, paid), result.getObject("last_paid", LocalDateTime.class),
                            "%02d/%d".formatted(result.getInt("period_month"), result.getInt("period_year")),
                            result.getObject("due_date", LocalDate.class)));
                }
            }
        }
        checkExportSize(export, debts.size());
        return new DebtPage(debts, summary);
    }

    public PaymentReceipt recordPayment(long chargeId, BigDecimal amount, String payerName, LocalDate paidOn,
                                        PaymentMethod method, String reference, String note, long userId,
                                        BigDecimal expectedBalance) throws SQLException {
        String paymentReference = reference == null ? "" : reference.strip();
        if (paymentReference.isEmpty() || paymentReference.length() > 120) {
            throw new IllegalArgumentException("Mã giao dịch phải có từ 1 đến 120 ký tự.");
        }
        return inPaymentTransaction(database, connection -> {
            lockReference(connection, paymentReference);
            BankTransactionRepository.requireOutsideStatement(connection, paymentReference);
            return postPayment(connection, chargeId, amount, payerName, paidOn, method, paymentReference,
                    note, userId, expectedBalance).receipt();
        });
    }

    static <T> T inPaymentTransaction(Database database, PaymentTransaction<T> action) throws SQLException {
        return inPaymentTransaction(database, Connection.TRANSACTION_READ_COMMITTED, action);
    }

    private static <T> T inPaymentTransaction(Database database, int isolation, PaymentTransaction<T> action)
            throws SQLException {
        try (Connection connection = database.openConnection()) {
            connection.setTransactionIsolation(isolation);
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
    interface PaymentTransaction<T> {
        T run(Connection connection) throws SQLException;
    }

    record PostedPayment(long id, PaymentReceipt receipt) {}

    // A transaction-scoped row lock covers the gap before a reference exists in either ledger or statement.
    static void lockReference(Connection connection, String reference) throws SQLException {
        try (var lock = connection.prepareStatement("""
                INSERT INTO payment_reference_locks(reference_key) VALUES (UPPER(TRIM(?)))
                ON DUPLICATE KEY UPDATE reference_key = reference_key
                """)) {
            lock.setString(1, reference);
            lock.executeUpdate();
        }
    }

    static void requireUnpostedReference(Connection connection, String paymentReference) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement("""
                SELECT 1 FROM payments WHERE reference_key = UPPER(?)
                UNION ALL SELECT 1 FROM contributions WHERE reference_key = UPPER(?)
                UNION ALL SELECT 1 FROM transfer_submissions WHERE status = 'CONFIRMED' AND active_reference = UPPER(?)
                UNION ALL SELECT 1 FROM bank_transactions WHERE payment_id IS NOT NULL AND reference_key = UPPER(?)
                LIMIT 1
                """)) {
            query.setString(1, paymentReference);
            query.setString(2, paymentReference);
            query.setString(3, paymentReference);
            query.setString(4, paymentReference);
            try (ResultSet result = query.executeQuery()) {
                if (result.next()) throw new IllegalArgumentException("Mã giao dịch đã được ghi nhận.");
            }
        }
    }

    static PostedPayment postPayment(Connection connection, long chargeId, BigDecimal amount, String payerName,
                                     LocalDate paidOn, PaymentMethod method, String paymentReference,
                                     String note, long userId, BigDecimal expectedBalance) throws SQLException {
        requireUnpostedReference(connection, paymentReference);
        ChargeLedger ledger = lockChargeLedger(connection, chargeId);
        if (ledger == null) throw new IllegalArgumentException("Không tìm thấy khoản phải thu.");
        BigDecimal balance = ledger.balance();
        if (expectedBalance != null && balance.compareTo(expectedBalance) != 0) {
            throw new IllegalStateException("Dư nợ đã thay đổi. Hãy mở lại phiếu thu để kiểm tra số tiền còn nợ.");
        }
        PeriodLock.requireOpenCharge(connection, chargeId);
        PeriodLock.requireOpen(connection, paidOn);
        BillingRules.validatePayment(amount, balance);
        BigDecimal applied = amount.min(balance);
        BigDecimal credit = amount.subtract(applied);
        long paymentId = insertPayment(connection, chargeId, amount, payerName, paidOn, method, paymentReference,
                note, userId, applied);
        if (credit.signum() > 0) {
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO apartment_credits(apartment_id, source_payment_id, amount, remaining_amount) VALUES (?, ?, ?, ?)")) {
                insert.setLong(1, ledger.apartmentId());
                insert.setLong(2, paymentId);
                insert.setBigDecimal(3, credit);
                insert.setBigDecimal(4, credit);
                insert.executeUpdate();
            }
        }
        try (var recipients = connection.prepareStatement("""
                INSERT INTO pending_payment_alerts(recipient_id, payment_id)
                SELECT id, ? FROM app_users WHERE apartment_id = ? AND active AND role = 'RESIDENT'
                """)) {
            recipients.setLong(1, paymentId);
            recipients.setLong(2, ledger.apartmentId());
            recipients.executeUpdate();
        }
        return new PostedPayment(paymentId, new PaymentReceipt(amount, applied, credit));
    }

    record ChargeLedger(long apartmentId, BigDecimal balance) {}

    static ChargeLedger lockChargeLedger(Connection connection, long chargeId) throws SQLException {
        long apartmentId;
        BigDecimal chargeAmount;
        try (PreparedStatement lock = connection.prepareStatement(
                "SELECT apartment_id, amount FROM charges WHERE id = ? FOR UPDATE")) {
            lock.setLong(1, chargeId);
            try (ResultSet result = lock.executeQuery()) {
                if (!result.next()) return null;
                apartmentId = result.getLong("apartment_id");
                chargeAmount = result.getBigDecimal("amount");
            }
        }
        return new ChargeLedger(apartmentId, chargeAmount.subtract(appliedToCharge(connection, chargeId)));
    }

    private static long insertPayment(Connection connection, long chargeId, BigDecimal amount, String payerName,
                                      LocalDate paidOn, PaymentMethod method, String paymentReference,
                                      String note, long userId, BigDecimal applied) throws SQLException {
        String sql = "INSERT INTO payments(charge_id, payer_name, paid_at, amount, applied_amount, method, reference, note, recorded_by, recorded_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP)";
        try (PreparedStatement insert = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            insert.setLong(1, chargeId);
            insert.setString(2, payerName);
            insert.setObject(3, paidOn.atStartOfDay());
            insert.setBigDecimal(4, amount);
            insert.setBigDecimal(5, applied);
            insert.setString(6, method.name());
            insert.setString(7, paymentReference);
            insert.setString(8, blankToNull(note));
            insert.setLong(9, userId);
            insertReceipt(insert);
            try (ResultSet keys = insert.getGeneratedKeys()) {
                if (!keys.next()) throw new SQLException("Kh\u00f4ng t\u1ea1o \u0111\u01b0\u1ee3c phi\u1ebfu thu.");
                return keys.getLong(1);
            }
        }
    }

    public PaymentCorrection correctPayment(long paymentId, PaymentCorrection.Request request, long userId,
                                             LocalDate today) throws SQLException {
        return inPaymentTransaction(database, connection -> {
            // Serialize the idempotency lookup and the allocation snapshot for this receipt only.
            try (var lock = connection.prepareStatement("SELECT id FROM payments WHERE id = ? FOR UPDATE")) {
                lock.setLong(1, paymentId);
                try (var result = lock.executeQuery()) {
                    if (!result.next()) throw new IllegalArgumentException("Không tìm thấy phiếu thu.");
                }
            }
            return PaymentCorrectionRepository.append(connection, paymentId, request, userId, today);
        });
    }

    public List<PaymentCorrection> listPaymentCorrections(long paymentId, long userId) throws SQLException {
        try (Connection connection = database.openConnection()) {
            return PaymentCorrectionRepository.list(connection, paymentId, userId);
        }
    }

    public java.util.Map<String, BigDecimal> paymentCashByFeeForMonth(YearMonth month) throws SQLException {
        String sql = """
                SELECT f.name, SUM(activity.amount) AS received
                FROM (
                    SELECT charge_id, amount FROM payments WHERE paid_at >= ? AND paid_at < ?
                    UNION ALL
                    SELECT p.charge_id, pc.cash_delta FROM payment_corrections pc
                    JOIN payments p ON p.id = pc.payment_id
                    WHERE pc.effective_date >= ? AND pc.effective_date < ? AND pc.cash_delta <> 0
                ) activity
                JOIN charges c ON c.id = activity.charge_id
                JOIN fee_types f ON f.id = c.fee_type_id
                GROUP BY f.name
                ORDER BY f.name
                """;
        try (Connection connection = database.openConnection(); PreparedStatement query = connection.prepareStatement(sql)) {
            LocalDate start = month.atDay(1);
            LocalDate end = start.plusMonths(1);
            query.setObject(1, start.atStartOfDay());
            query.setObject(2, end.atStartOfDay());
            query.setObject(3, start);
            query.setObject(4, end);
            try (ResultSet result = query.executeQuery()) {
                var cashByFee = new java.util.LinkedHashMap<String, BigDecimal>();
                while (result.next()) cashByFee.put(result.getString("name"), result.getBigDecimal("received"));
                return cashByFee;
            }
        }
    }

    public List<AnnualFeeEntry> listAnnualFeeEntries(long residentUserId, LocalDate start,
                                                     LocalDate end) throws SQLException {
        String sql = """
                WITH household_receipts AS (
                    SELECT pm.id, pm.paid_at, pm.amount, COALESCE(c.apartment_code_snapshot, a.code) AS code,
                           f.name AS fee_name, CONCAT(LPAD(p.period_month, 2, '0'), '/', p.period_year) AS period_label
                    FROM app_users u
                    JOIN apartments a ON a.id = u.apartment_id
                    JOIN charges c ON c.apartment_id = a.id
                    JOIN payments pm ON pm.charge_id = c.id
                    JOIN billing_periods p ON p.id = c.billing_period_id
                    JOIN fee_types f ON f.id = c.fee_type_id
                    WHERE u.id = ? AND u.active = TRUE AND u.role = 'RESIDENT'
                      AND NOT EXISTS (SELECT 1 FROM household_handovers h WHERE h.apartment_id = a.id AND pm.id <= h.last_payment)
                ), activity AS (
                    SELECT id, DATE(paid_at) AS activity_date, code, fee_name, period_label, amount,
                           'RECEIPT' AS kind, 0 AS correction_id
                    FROM household_receipts WHERE paid_at >= ? AND paid_at < ?
                    UNION ALL
                    SELECT r.id, pc.effective_date, r.code, r.fee_name, r.period_label, pc.cash_delta, pc.kind, pc.id
                    FROM household_receipts r JOIN payment_corrections pc ON pc.payment_id = r.id
                    WHERE pc.effective_date >= ? AND pc.effective_date < ? AND pc.cash_delta <> 0
                )
                SELECT id, activity_date, code, fee_name, period_label, amount, kind
                FROM activity ORDER BY activity_date, id, correction_id
                """;
        List<AnnualFeeEntry> entries = new ArrayList<>();
        try (Connection connection = database.openConnection(); PreparedStatement query = connection.prepareStatement(sql)) {
            query.setLong(1, residentUserId);
            query.setObject(2, start);
            query.setObject(3, end);
            query.setObject(4, start);
            query.setObject(5, end);
            try (ResultSet result = query.executeQuery()) {
                while (result.next()) entries.add(new AnnualFeeEntry(
                        result.getLong("id"), result.getObject("activity_date", LocalDate.class), result.getString("code"),
                        result.getString("fee_name"), result.getString("period_label"), result.getBigDecimal("amount"),
                        AnnualFeeEntry.Kind.valueOf(result.getString("kind"))));
            }
        }
        return entries;
    }

    public List<PaymentRecord> listPayments(String search) throws SQLException {
        return listPayments(search, null);
    }

    public List<PaymentRecord> listPayments(String search, Long apartmentId) throws SQLException {
        return listPayments(search, apartmentId, null, 0);
    }

    public List<PaymentRecord> listPayments(String search, Long apartmentId, LocalDate day, int maxRows) throws SQLException {
        String sql = """
                SELECT pm.id, COALESCE(c.apartment_code_snapshot, a.code) AS code,
                       COALESCE(%1$s, a.household_name) AS household_name, f.name AS fee_name,
                       CONCAT(LPAD(p.period_month, 2, '0'), '/', p.period_year) AS period_label,
                       pm.paid_at, pm.payer_name, pm.amount, pm.applied_amount,
                       pm.method, pm.reference, pm.note, u.display_name
                FROM payments pm
                JOIN charges c ON c.id = pm.charge_id
                JOIN apartments a ON a.id = c.apartment_id
                JOIN fee_types f ON f.id = c.fee_type_id
                JOIN billing_periods p ON p.id = c.billing_period_id
                JOIN app_users u ON u.id = pm.recorded_by
                WHERE (? IS NULL OR (c.apartment_id = ? AND NOT EXISTS (
                    SELECT 1 FROM household_handovers h WHERE h.apartment_id = a.id AND pm.id <= h.last_payment)))
                  AND (? = '' OR a.code LIKE ? OR a.household_name LIKE ? OR f.name LIKE ?
                             OR pm.payer_name LIKE ? OR pm.reference LIKE ? OR pm.note LIKE ?
                             OR c.apartment_code_snapshot LIKE ? OR %1$s LIKE ?
                             OR CONCAT('PT-', pm.id) = UPPER(?))
                %2$s
                ORDER BY pm.paid_at DESC, pm.id DESC
                """.formatted(householdSnapshot(apartmentId),
                (day == null ? "" : "AND pm.paid_at >= ? AND pm.paid_at < ?\n")
                // Dashboard feeds (one day, or the newest few) show received money; the full history keeps voided receipts.
                + (day == null && maxRows == 0 ? "" : """
                AND NOT EXISTS (SELECT 1 FROM payment_corrections pc WHERE pc.payment_id = pm.id AND pc.kind = 'VOID')
                """));
        List<PaymentRecord> payments = new ArrayList<>();
        String term = search == null ? "" : search.trim();
        String pattern = "%" + term + "%";
        try (Connection connection = database.openConnection(); PreparedStatement query = connection.prepareStatement(sql)) {
            query.setObject(1, apartmentId, java.sql.Types.BIGINT);
            query.setObject(2, apartmentId, java.sql.Types.BIGINT);
            query.setString(3, term);
            for (int index = 4; index <= 11; index++) query.setString(index, pattern);
            query.setString(12, term);
            if (day != null) {
                query.setObject(13, day.atStartOfDay());
                query.setObject(14, day.plusDays(1).atStartOfDay());
            }
            query.setMaxRows(maxRows);
            try (ResultSet result = query.executeQuery()) {
                while (result.next()) {
                    payments.add(new PaymentRecord(result.getLong("id"), result.getString("code"),
                            result.getString("household_name"), result.getString("fee_name"),
                            result.getString("period_label"), result.getObject("paid_at", LocalDateTime.class),
                            result.getString("payer_name"), result.getBigDecimal("amount"),
                            result.getBigDecimal("applied_amount"), PaymentMethod.valueOf(result.getString("method")),
                            result.getString("reference"), result.getString("note"), result.getString("display_name")));
                }
            }
        }
        return payments;
    }

    public List<PaymentApplication> listPaymentApplications(long chargeId, long apartmentId) throws SQLException {
        String sql = """
                WITH selected_charge AS (SELECT id, apartment_id FROM charges WHERE id = ? AND apartment_id = ?)
                SELECT pm.id AS receipt_id, pm.reference, pm.method, pm.paid_at AS applied_at,
                       %s AS applied_amount, FALSE AS from_credit
                FROM selected_charge c JOIN payments pm ON pm.charge_id = c.id
                WHERE NOT EXISTS (SELECT 1 FROM household_handovers h WHERE h.apartment_id = c.apartment_id AND pm.id <= h.last_payment)
                UNION ALL
                SELECT pm.id, pm.reference, pm.method, ca.applied_at, ca.amount, TRUE
                FROM selected_charge c
                JOIN credit_applications ca ON ca.charge_id = c.id
                JOIN apartment_credits ac ON ac.id = ca.credit_id AND ac.apartment_id = c.apartment_id
                JOIN payments pm ON pm.id = ac.source_payment_id
                WHERE NOT EXISTS (SELECT 1 FROM household_handovers h WHERE h.apartment_id = c.apartment_id AND pm.id <= h.last_payment)
                ORDER BY applied_at DESC, receipt_id DESC
                """.formatted(EFFECTIVE_ALLOCATION);
        List<PaymentApplication> applications = new ArrayList<>();
        try (Connection connection = database.openConnection(); PreparedStatement query = connection.prepareStatement(sql)) {
            query.setLong(1, chargeId);
            query.setLong(2, apartmentId);
            try (ResultSet result = query.executeQuery()) {
                while (result.next()) {
                    applications.add(new PaymentApplication(result.getLong("receipt_id"), result.getString("reference"),
                            PaymentMethod.valueOf(result.getString("method")), result.getObject("applied_at", LocalDateTime.class),
                            result.getBigDecimal("applied_amount"), result.getBoolean("from_credit")));
                }
            }
        }
        return applications;
    }

    public List<ContributionRecord> listContributions() throws SQLException {
        return listContributions(null, null);
    }

    public List<ContributionRecord> listContributions(Long feeTypeId, Long apartmentId) throws SQLException {
        String sql = """
                SELECT c.id, a.code, a.household_name, f.name AS fee_name, c.received_on,
                       c.amount, c.method, c.reference, c.note, u.display_name
                FROM contributions c
                JOIN apartments a ON a.id = c.apartment_id
                JOIN fee_types f ON f.id = c.fee_type_id
                JOIN app_users u ON u.id = c.recorded_by
                WHERE (? IS NULL OR c.fee_type_id = ?) AND (? IS NULL OR (c.apartment_id = ? AND NOT EXISTS (
                    SELECT 1 FROM household_handovers h WHERE h.apartment_id = a.id AND c.id <= h.last_contribution)))
                ORDER BY c.received_on DESC, c.id DESC
                """;
        List<ContributionRecord> records = new ArrayList<>();
        try (Connection connection = database.openConnection(); PreparedStatement query = connection.prepareStatement(sql)) {
            query.setObject(1, feeTypeId, Types.BIGINT);
            query.setObject(2, feeTypeId, Types.BIGINT);
            query.setObject(3, apartmentId, Types.BIGINT);
            query.setObject(4, apartmentId, Types.BIGINT);
            try (ResultSet result = query.executeQuery()) {
                while (result.next()) records.add(new ContributionRecord(result.getLong("id"),
                        result.getString("code"), result.getString("household_name"), result.getString("fee_name"),
                        result.getDate("received_on").toLocalDate(), result.getBigDecimal("amount"),
                        PaymentMethod.valueOf(result.getString("method")), result.getString("reference"),
                        result.getString("note"), result.getString("display_name")));
            }
        }
        return records;
    }

    public void recordContribution(Contribution contribution, long userId) throws SQLException {
        String sql = """
                INSERT INTO contributions(fee_type_id, apartment_id, received_on, amount, method, reference, note, recorded_by)
                SELECT f.id, a.id, ?, ?, ?, ?, ?, ?
                FROM fee_types f
                JOIN apartments a ON a.id = ?
                LEFT JOIN contribution_campaigns c ON c.fee_type_id = f.id
                WHERE f.id = ? AND f.required = FALSE AND f.active = TRUE
                  AND f.calculation_basis = 'VOLUNTARY' AND a.active = TRUE
                  AND (c.fee_type_id IS NULL OR ? BETWEEN c.start_date AND c.end_date)
                """;
        inPaymentTransaction(database, connection -> {
            PeriodLock.requireOpen(connection, contribution.receivedOn());
            String reference = contribution.reference() == null ? "" : contribution.reference().strip();
            if (contribution.method() == PaymentMethod.BANK_TRANSFER) {
                if (reference.isEmpty()) throw new IllegalArgumentException("Hãy nhập mã giao dịch chuyển khoản.");
                lockReference(connection, reference);
                requireUnpostedReference(connection, reference);
                BankTransactionRepository.requireCompatibleStatement(connection, reference, contribution);
            }
            try (PreparedStatement insert = connection.prepareStatement(sql)) {
                insert.setDate(1, Date.valueOf(contribution.receivedOn()));
                insert.setBigDecimal(2, contribution.amount());
                insert.setString(3, contribution.method().name());
                insert.setString(4, blankToNull(reference));
                insert.setString(5, blankToNull(contribution.note()));
                insert.setLong(6, userId);
                insert.setLong(7, contribution.apartmentId());
                insert.setLong(8, contribution.feeTypeId());
                insert.setDate(9, Date.valueOf(contribution.receivedOn()));
                if (insertReceipt(insert) != 1) {
                    throw new IllegalArgumentException("Chọn quỹ và căn hộ đang áp dụng; ngày nhận phải nằm trong thời gian của quỹ.");
                }
            }
            return null;
        });
    }

    private static int insertReceipt(PreparedStatement insert) throws SQLException {
        try {
            return insert.executeUpdate();
        } catch (SQLException error) {
            if (error.getErrorCode() != 1062) throw error;
            throw new IllegalArgumentException("Mã giao dịch đã được ghi nhận.", error);
        }
    }

    public DashboardSummary dashboard() throws SQLException {
        return dashboard(null);
    }

    public DashboardSummary dashboard(AppUser user) throws SQLException {
        List<BillingPeriod> periods = listBillingPeriods();
        if (periods.isEmpty()) return new DashboardSummary("Chưa phát hành", BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, 0, 0, 0);
        BillingPeriod current = periods.getFirst();
        boolean resident = user != null && user.role() == Role.RESIDENT;
        List<ChargeSummary> charges = resident && user.apartmentId() == null
                ? List.of() : listCharges(current.id(), "", resident ? user.apartmentId() : null);
        BigDecimal total = charges.stream().map(ChargeSummary::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal paid = charges.stream().map(ChargeSummary::paid).reduce(BigDecimal.ZERO, BigDecimal::add);
        long paidCount = charges.stream().filter(c -> c.status() == ChargeStatus.PAID).count();
        long openCount = charges.stream().filter(c -> c.balance().signum() > 0).count();
        int apartments = (int) charges.stream().mapToLong(ChargeSummary::apartmentId).distinct().count();
        return new DashboardSummary(current.label(), total, paid, total.subtract(paid), apartments,
                Math.toIntExact(paidCount), Math.toIntExact(openCount));
    }

    private static BillingPeriod readPeriod(ResultSet result) throws SQLException {
        Date issue = result.getDate("issue_date");
        Date due = result.getDate("due_date");
        return new BillingPeriod(result.getLong("id"), result.getInt("period_year"), result.getInt("period_month"),
                issue.toLocalDate(), due.toLocalDate(), result.getInt("charge_count"), result.getBigDecimal("total_amount"),
                result.getBoolean("closed"));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private record ChargeInput(long apartmentId, String apartmentCode, String householdName, long feeId,
                               CalculationBasis basis, BigDecimal quantity, BigDecimal unitPrice,
                               BigDecimal amount, LocalDate prorationDate, VehicleDays vehicleDays) {}

    private record Draft(List<ChargeInput> inputs, java.util.Set<Long> homes, BillingPreview preview) {}
}
