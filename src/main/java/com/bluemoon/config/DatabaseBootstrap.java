package com.bluemoon.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public final class DatabaseBootstrap {
    private final Database database;

    public DatabaseBootstrap(Database database) {
        this.database = database;
    }

    public void initialize() throws SQLException, IOException {
        try (Connection connection = database.openConnection(); Statement statement = connection.createStatement()) {
            applySchema(statement, "schema");
            ensureApartmentProfile(connection);
            ensureResidentProfile(connection);
            ensureUserProfile(connection);
            ensureFeeCalculationBasis(connection);
            ensureFeeProfile(connection);
            ensureFeeRateProfile(connection);
            if (!hasColumn(connection, "vehicles", "registered_from")) {
                statement.executeUpdate("ALTER TABLE vehicles ADD COLUMN registered_from DATE NULL, "
                        + "ADD COLUMN stopped_on DATE NULL, ADD KEY ix_vehicle_history (license_plate, stopped_on)");
            }
            if (!hasColumn(connection, "resident_requests", "revision")) {
                statement.executeUpdate("ALTER TABLE resident_requests ADD COLUMN revision BIGINT NOT NULL DEFAULT 1");
            }
            if (!hasColumn(connection, "billing_periods", "closed")) {
                statement.executeUpdate("ALTER TABLE billing_periods ADD COLUMN closed BOOLEAN NOT NULL DEFAULT FALSE");
            }
            ensureChargeIdentity(connection);
            ensurePaymentProfile(connection);
            ensurePaymentReferences(connection);
            if (!hasColumn(connection, "resident_notices", "body_snapshot")) {
                statement.executeUpdate("ALTER TABLE resident_notices ADD COLUMN period_snapshot VARCHAR(7) NULL, "
                        + "ADD COLUMN due_date_snapshot DATE NULL, ADD COLUMN body_snapshot MEDIUMTEXT NULL");
            }
            if (!columnType(connection, "resident_notice_emails", "status").contains("SIMULATED")) {
                statement.executeUpdate("ALTER TABLE resident_notice_emails MODIFY status "
                        + "ENUM('QUEUED', 'SENDING', 'ACCEPTED', 'FAILED', 'UNKNOWN', 'SIMULATED') NOT NULL DEFAULT 'QUEUED'");
            }
            for (String module : java.util.List.of("household", "community", "facilities", "latefees")) {
                applySchema(statement, module);
            }
            if (!columnType(connection, "access_cards", "status").contains("LOCKED")) {
                statement.executeUpdate("ALTER TABLE access_cards MODIFY status "
                        + "ENUM('ACTIVE', 'LOST', 'RETURNED', 'LOCKED') NOT NULL DEFAULT 'ACTIVE'");
            }
            if (!hasColumn(connection, "expenses", "revision")) {
                statement.executeUpdate("ALTER TABLE expenses ADD COLUMN revision BIGINT NOT NULL DEFAULT 0");
            }
            if (!hasColumn(connection, "late_fee_decisions", "automatic")) {
                // Earlier catalogues allowed reactivating a generated interest type.
                statement.executeUpdate("""
                        UPDATE fee_types f JOIN charges c ON c.fee_type_id=f.id
                        JOIN late_fee_decisions d ON d.posted_charge_id=c.id
                        SET f.active=FALSE WHERE f.active AND NOT f.required AND f.calculation_basis='FIXED'
                        """);
                statement.executeUpdate("ALTER TABLE late_fee_decisions ADD COLUMN automatic BOOLEAN NOT NULL DEFAULT FALSE");
            }
            if (!hasColumn(connection, "late_fee_policies", "auto_on_issue")) {
                statement.executeUpdate("ALTER TABLE late_fee_policies ADD COLUMN auto_on_issue BOOLEAN NOT NULL DEFAULT FALSE");
            }
        }
    }

    private static void applySchema(Statement statement, String name) throws IOException, SQLException {
        try (InputStream input = DatabaseBootstrap.class.getResourceAsStream("/db/" + name + ".sql")) {
            if (input == null) throw new IOException("Thiếu cấu trúc cơ sở dữ liệu " + name);
            for (String sql : new String(input.readAllBytes(), StandardCharsets.UTF_8).split(";")) {
                if (!sql.isBlank()) statement.execute(sql);
            }
        }
    }

    private static void ensureChargeIdentity(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            if (!hasColumn(connection, "charges", "apartment_code_snapshot")) {
                statement.executeUpdate("ALTER TABLE charges ADD COLUMN apartment_code_snapshot VARCHAR(20) NULL");
            }
            if (!hasColumn(connection, "charges", "household_name_snapshot")) {
                statement.executeUpdate("ALTER TABLE charges ADD COLUMN household_name_snapshot VARCHAR(120) NULL");
            }
            if (!hasColumn(connection, "charges", "vehicle_days_snapshot")) {
                statement.executeUpdate("ALTER TABLE charges ADD COLUMN vehicle_days_snapshot INT UNSIGNED NULL");
            }
            if (!hasColumn(connection, "charges", "service_move_in_date_snapshot")) {
                statement.executeUpdate("ALTER TABLE charges ADD COLUMN service_move_in_date_snapshot DATE NULL");
            }
        }
    }

    private static void ensurePaymentProfile(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            if (!hasColumn(connection, "payments", "recorded_at")) {
                statement.executeUpdate("ALTER TABLE payments ADD COLUMN recorded_at TIMESTAMP NULL DEFAULT NULL");
            }
            if (!hasColumn(connection, "payments", "payer_name")) {
                statement.executeUpdate("ALTER TABLE payments ADD COLUMN payer_name VARCHAR(50) NULL");
            }
            if (!hasColumn(connection, "payments", "applied_amount")) {
                statement.executeUpdate("ALTER TABLE payments ADD COLUMN applied_amount DECIMAL(15, 0) NULL");
            }
            if (isNullable(connection, "payments", "payer_name")) {
                statement.executeUpdate("UPDATE payments SET payer_name = 'Chưa ghi nhận' WHERE payer_name IS NULL OR payer_name = ''");
                statement.executeUpdate("ALTER TABLE payments MODIFY payer_name VARCHAR(50) NOT NULL");
            }
            if (isNullable(connection, "payments", "applied_amount")) {
                statement.executeUpdate("UPDATE payments SET applied_amount = amount WHERE applied_amount IS NULL");
                statement.executeUpdate("ALTER TABLE payments MODIFY applied_amount DECIMAL(15, 0) NOT NULL");
            }
            if (!hasConstraint(connection, "payments", "chk_payment_applied")) {
                statement.executeUpdate("ALTER TABLE payments ADD CONSTRAINT chk_payment_applied "
                        + "CHECK (applied_amount >= 0 AND applied_amount <= amount)");
            }
        }
    }

    private static void ensurePaymentReferences(Connection connection) throws SQLException {
        String key = "NULLIF(UPPER(TRIM(reference)), '')";
        ensureReferenceKey(connection, "payments", "uq_payment_reference", key);
        ensureReferenceKey(connection, "contributions", "uq_contribution_reference",
                "IF(method = 'BANK_TRANSFER', " + key + ", NULL)");
        ensureReferenceKey(connection, "bank_transactions", "uq_bank_reference", key);
        if (!hasColumn(connection, "bank_transactions", "contribution_id")) {
            try (var statement = connection.createStatement()) {
                statement.executeUpdate("""
                        ALTER TABLE bank_transactions
                            ADD COLUMN contribution_id BIGINT NULL UNIQUE,
                            ADD CONSTRAINT fk_bank_contribution FOREIGN KEY (contribution_id) REFERENCES contributions(id) ON DELETE RESTRICT,
                            DROP CHECK chk_bank_match,
                            ADD CONSTRAINT chk_bank_match_target CHECK (
                                (payment_id IS NULL AND contribution_id IS NULL AND matched_by IS NULL AND matched_at IS NULL)
                                OR ((payment_id IS NULL) <> (contribution_id IS NULL) AND matched_by IS NOT NULL AND matched_at IS NOT NULL)
                            )
                        """);
            }
        }
        com.bluemoon.dao.BankTransactionRepository.repairConfirmedTransfers(connection);
    }

    private static void ensureReferenceKey(Connection connection, String table, String index, String expression)
            throws SQLException {
        if (hasIndex(connection, table, index)) return;
        // One atomic ALTER per ledger: duplicates must be reviewed, never deleted or silently renumbered.
        String column = hasColumn(connection, table, "reference_key") ? "" :
                "ADD COLUMN reference_key VARCHAR(120) GENERATED ALWAYS AS (" + expression + ") STORED, ";
        try (var statement = connection.createStatement()) {
            statement.executeUpdate("ALTER TABLE " + table + " " + column + "ADD UNIQUE KEY " + index + " (reference_key)");
        } catch (SQLException error) {
            if (error.getErrorCode() != 1062) throw error;
            throw new SQLException("Trùng mã giao dịch trong " + table + ". Hãy đối soát trước khi nâng cấp.", error);
        }
    }

    private static void ensureFeeCalculationBasis(Connection connection) throws SQLException {
        String feeType = columnType(connection, "fee_types", "calculation_basis");
        if (!feeType.contains("PER_MOTORCYCLE") || !feeType.contains("PER_CAR")
                || !feeType.contains("EXTERNAL_BILL")) {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("ALTER TABLE fee_types MODIFY calculation_basis "
                        + "ENUM('PER_M2', 'PER_RESIDENT', 'PER_MOTORCYCLE', 'PER_CAR', 'FIXED', 'EXTERNAL_BILL', 'VOLUNTARY') NOT NULL");
            }
        }
        String chargeBasis = columnType(connection, "charges", "calculation_basis_snapshot");
        if (!chargeBasis.contains("PER_MOTORCYCLE") || !chargeBasis.contains("PER_CAR")
                || !chargeBasis.contains("EXTERNAL_BILL")) {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("ALTER TABLE charges MODIFY calculation_basis_snapshot "
                        + "ENUM('PER_M2', 'PER_RESIDENT', 'PER_MOTORCYCLE', 'PER_CAR', 'FIXED', 'EXTERNAL_BILL') NOT NULL");
            }
        }
    }

    private static void ensureFeeProfile(Connection connection) throws SQLException {
        if (!hasColumn(connection, "fee_types", "active")) {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("ALTER TABLE fee_types ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE");
            }
        }
    }

    private static void ensureResidentProfile(Connection connection) throws SQLException {
        if (hasColumn(connection, "residents", "move_out_date")) return;
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    ALTER TABLE residents
                        ADD COLUMN move_out_date DATE NULL,
                        MODIFY COLUMN head_apartment_id BIGINT GENERATED ALWAYS AS (
                            IF(move_out_date IS NULL AND relationship = 'HEAD', apartment_id, NULL)
                        ) STORED,
                        ADD COLUMN active_national_id VARCHAR(12) GENERATED ALWAYS AS (
                            IF(move_out_date IS NULL, national_id, NULL)
                        ) STORED,
                        ADD UNIQUE KEY uq_resident_active_national_id (active_national_id),
                        DROP INDEX national_id,
                        ADD CONSTRAINT chk_resident_dates CHECK (move_out_date IS NULL OR move_out_date >= move_in_date)
                    """);
        }
    }

    private static void ensureFeeRateProfile(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            if (hasConstraint(connection, "fee_rates", "chk_fee_rate_positive")) {
                statement.executeUpdate("ALTER TABLE fee_rates DROP CHECK chk_fee_rate_positive");
            }
            if (!hasConstraint(connection, "fee_rates", "chk_fee_rate_nonnegative")) {
                statement.executeUpdate("ALTER TABLE fee_rates ADD CONSTRAINT chk_fee_rate_nonnegative "
                        + "CHECK (unit_price >= 0)");
            }
        }
    }

    private static void ensureUserProfile(Connection connection) throws SQLException {
        if (!hasColumn(connection, "app_users", "session_version")) {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("ALTER TABLE app_users ADD COLUMN session_version BIGINT NOT NULL DEFAULT 0");
            }
        }
        String roleType = columnType(connection, "app_users", "role");
        if (!roleType.contains("RESIDENT")) {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("ALTER TABLE app_users MODIFY role "
                        + "ENUM('ADMIN', 'ACCOUNTANT', 'RESIDENT') NOT NULL");
            }
        }
        if (!hasColumn(connection, "app_users", "apartment_id")) {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("ALTER TABLE app_users ADD COLUMN apartment_id BIGINT NULL AFTER role");
            }
        }
        if (!hasColumn(connection, "app_users", "email")) {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("ALTER TABLE app_users ADD COLUMN email VARCHAR(254) NULL AFTER display_name");
            }
        }
        if (!hasColumn(connection, "app_users", "phone")) {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("ALTER TABLE app_users ADD COLUMN phone VARCHAR(20) NULL AFTER email");
            }
        }
        try (Statement statement = connection.createStatement()) {
            boolean addForeignKey = !hasConstraint(connection, "app_users", "fk_app_users_apartment");
            boolean addRoleCheck = !hasConstraint(connection, "app_users", "chk_app_users_role_apartment");
            if (addForeignKey || addRoleCheck) {
                try (var invalid = statement.executeQuery("""
                        SELECT u.id FROM app_users u LEFT JOIN apartments a ON a.id = u.apartment_id
                        WHERE (u.role = 'RESIDENT' AND (a.id IS NULL OR (u.active AND NOT a.active)))
                           OR (u.role <> 'RESIDENT' AND u.apartment_id IS NOT NULL) LIMIT 1
                        """)) {
                    if (invalid.next()) throw new SQLException("Kiểm tra liên kết căn hộ của tài khoản ID "
                            + invalid.getLong(1) + " trước khi nâng cấp cơ sở dữ liệu.");
                }
                if (addForeignKey) statement.executeUpdate("ALTER TABLE app_users ADD CONSTRAINT fk_app_users_apartment "
                        + "FOREIGN KEY (apartment_id) REFERENCES apartments(id)");
                if (addRoleCheck) statement.executeUpdate("ALTER TABLE app_users ADD CONSTRAINT chk_app_users_role_apartment "
                        + "CHECK ((role = 'RESIDENT') = (apartment_id IS NOT NULL))");
            }
            if (columnType(connection, "resident_requests", "reporter_name").equalsIgnoreCase("varchar(100)")) {
                statement.executeUpdate("ALTER TABLE resident_requests MODIFY reporter_name VARCHAR(120) NOT NULL");
            }
            if (!hasIndex(connection, "app_users", "uq_app_users_email")) {
                statement.executeUpdate("ALTER TABLE app_users ADD UNIQUE KEY uq_app_users_email (email)");
            }
            if (!hasIndex(connection, "app_users", "uq_app_users_phone")) {
                statement.executeUpdate("ALTER TABLE app_users ADD UNIQUE KEY uq_app_users_phone (phone)");
            }
        }
    }

    private static String columnType(Connection connection, String table, String column) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT column_type FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = ? AND column_name = ?")) {
            query.setString(1, table);
            query.setString(2, column);
            try (ResultSet result = query.executeQuery()) {
                if (!result.next()) throw new SQLException("Không tìm thấy cột " + table + "." + column + ".");
                return result.getString(1);
            }
        }
    }

    private static void ensureApartmentProfile(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            if (!hasColumn(connection, "apartments", "location")) {
                statement.executeUpdate("ALTER TABLE apartments ADD COLUMN location VARCHAR(255) NULL");
            }
            if (!hasColumn(connection, "apartments", "household_code")) {
                statement.executeUpdate("ALTER TABLE apartments ADD COLUMN household_code VARCHAR(20) NULL");
            }
            if (!hasColumn(connection, "apartments", "move_in_date")) {
                statement.executeUpdate("ALTER TABLE apartments ADD COLUMN move_in_date DATE NULL");
            }
            if (!hasColumn(connection, "apartments", "household_move_in_date")) {
                statement.executeUpdate("ALTER TABLE apartments ADD COLUMN household_move_in_date DATE NULL");
            }
            if (!hasColumn(connection, "apartments", "occupancy_status")) {
                statement.executeUpdate("ALTER TABLE apartments ADD COLUMN occupancy_status "
                        + "ENUM('OCCUPIED', 'VACANT', 'RENTED') NOT NULL DEFAULT 'OCCUPIED'");
            }
            statement.executeUpdate("UPDATE apartments SET household_code = CONCAT('HK-', LPAD(id, 6, '0')) "
                    + "WHERE household_code IS NULL OR household_code = ''");
            statement.executeUpdate("UPDATE apartments SET move_in_date = DATE(created_at) WHERE move_in_date IS NULL");
            if (isNullable(connection, "apartments", "household_code")) {
                statement.executeUpdate("ALTER TABLE apartments MODIFY household_code VARCHAR(20) NOT NULL");
            }
            if (isNullable(connection, "apartments", "move_in_date")) {
                statement.executeUpdate("ALTER TABLE apartments MODIFY move_in_date DATE NOT NULL");
            }
            if (!hasIndex(connection, "apartments", "uq_apartment_household_code")) {
                statement.executeUpdate("ALTER TABLE apartments ADD UNIQUE KEY uq_apartment_household_code (household_code)");
            }
        }
    }

    private static boolean hasColumn(Connection connection, String table, String column) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = ? AND column_name = ?")) {
            query.setString(1, table);
            query.setString(2, column);
            try (ResultSet result = query.executeQuery()) {
                return result.next();
            }
        }
    }

    private static boolean isNullable(Connection connection, String table, String column) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT is_nullable FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = ? AND column_name = ?")) {
            query.setString(1, table);
            query.setString(2, column);
            try (ResultSet result = query.executeQuery()) {
                return result.next() && "YES".equals(result.getString(1));
            }
        }
    }

    private static boolean hasIndex(Connection connection, String table, String index) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT 1 FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = ? AND index_name = ?")) {
            query.setString(1, table);
            query.setString(2, index);
            try (ResultSet result = query.executeQuery()) {
                return result.next();
            }
        }
    }

    private static boolean hasConstraint(Connection connection, String table, String constraint) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT 1 FROM information_schema.table_constraints "
                        + "WHERE constraint_schema = DATABASE() AND table_name = ? "
                        + "AND constraint_name = ?")) {
            query.setString(1, table);
            query.setString(2, constraint);
            try (ResultSet result = query.executeQuery()) {
                return result.next();
            }
        }
    }
}
