CREATE TABLE IF NOT EXISTS apartments (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(20) NOT NULL UNIQUE,
    household_code VARCHAR(20) NOT NULL,
    location VARCHAR(255) NULL,
    area_m2 DECIMAL(10, 2) NOT NULL,
    household_name VARCHAR(120) NOT NULL,
    contact_phone VARCHAR(32) NOT NULL,
    move_in_date DATE NOT NULL,
    household_move_in_date DATE NULL,
    occupancy_status ENUM('OCCUPIED', 'VACANT', 'RENTED') NOT NULL DEFAULT 'OCCUPIED',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uq_apartment_household_code (household_code),
    CONSTRAINT chk_apartment_area CHECK (area_m2 > 0)
);

CREATE TABLE IF NOT EXISTS app_users (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    username VARCHAR(64) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    display_name VARCHAR(120) NOT NULL,
    email VARCHAR(254) NULL,
    phone VARCHAR(20) NULL,
    role ENUM('ADMIN', 'ACCOUNTANT', 'RESIDENT') NOT NULL,
    apartment_id BIGINT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    session_version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_app_users_email (email),
    UNIQUE KEY uq_app_users_phone (phone),
    CONSTRAINT fk_app_users_apartment FOREIGN KEY (apartment_id) REFERENCES apartments(id),
    CONSTRAINT chk_app_users_role_apartment CHECK ((role = 'RESIDENT') = (apartment_id IS NOT NULL))
);

CREATE TABLE IF NOT EXISTS account_login_state (
    user_id BIGINT NOT NULL PRIMARY KEY,
    failed_attempts TINYINT UNSIGNED NOT NULL DEFAULT 0,
    locked_until DATETIME NULL,
    CONSTRAINT fk_login_state_user FOREIGN KEY (user_id) REFERENCES app_users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS password_reset_events (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    administrator_username VARCHAR(64) NULL,
    reset_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY ix_password_reset_user (user_id, id),
    CONSTRAINT fk_password_reset_user FOREIGN KEY (user_id) REFERENCES app_users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS residents (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    apartment_id BIGINT NOT NULL,
    full_name VARCHAR(50) COLLATE utf8mb4_0900_ai_ci NOT NULL,
    date_of_birth DATE NOT NULL,
    gender ENUM('MALE', 'FEMALE') NOT NULL,
    national_id VARCHAR(12) NULL,
    relationship ENUM('HEAD', 'WIFE', 'HUSBAND', 'CHILD', 'PARENT', 'TENANT', 'OTHER') NOT NULL,
    move_in_date DATE NOT NULL,
    move_out_date DATE NULL,
    head_apartment_id BIGINT GENERATED ALWAYS AS (
        IF(move_out_date IS NULL AND relationship = 'HEAD', apartment_id, NULL)
    ) STORED,
    active_national_id VARCHAR(12) GENERATED ALWAYS AS (IF(move_out_date IS NULL, national_id, NULL)) STORED,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_resident_household_head (head_apartment_id),
    UNIQUE KEY uq_resident_active_national_id (active_national_id),
    KEY ix_resident_apartment (apartment_id),
    CONSTRAINT chk_resident_dates CHECK (move_out_date IS NULL OR move_out_date >= move_in_date),
    CONSTRAINT chk_resident_national_id CHECK (national_id IS NULL OR national_id REGEXP '^([0-9]{9}|[0-9]{12})$'),
    CONSTRAINT fk_resident_apartment FOREIGN KEY (apartment_id) REFERENCES apartments(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS account_recovery (
    user_id BIGINT NOT NULL PRIMARY KEY,
    resident_id BIGINT NOT NULL UNIQUE,
    verified_national_id VARCHAR(12) NOT NULL,
    verified_phone VARCHAR(20) NOT NULL,
    challenge_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NULL UNIQUE,
    otp_mac BINARY(32) NULL,
    requested_at TIMESTAMP NULL,
    failed_attempts TINYINT UNSIGNED NOT NULL DEFAULT 0,
    CONSTRAINT fk_recovery_user FOREIGN KEY (user_id) REFERENCES app_users(id) ON DELETE CASCADE,
    CONSTRAINT fk_recovery_resident FOREIGN KEY (resident_id) REFERENCES residents(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS residence_changes (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    resident_id BIGINT NOT NULL,
    status ENUM('PERMANENT_RESIDENCE', 'TEMPORARY_RESIDENCE', 'TEMPORARY_ABSENCE') NOT NULL,
    start_date DATE NOT NULL,
    end_date DATE NULL,
    reason VARCHAR(500) NOT NULL,
    recorded_by BIGINT NOT NULL,
    recorded_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY ix_residence_change_resident_dates (resident_id, start_date, end_date),
    CONSTRAINT chk_residence_change_dates CHECK (end_date IS NULL OR end_date >= start_date),
    CONSTRAINT fk_residence_change_resident FOREIGN KEY (resident_id) REFERENCES residents(id) ON DELETE RESTRICT,
    CONSTRAINT fk_residence_change_user FOREIGN KEY (recorded_by) REFERENCES app_users(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS vehicles (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    apartment_id BIGINT NOT NULL,
    vehicle_type ENUM('MOTORCYCLE', 'CAR') NOT NULL,
    license_plate VARCHAR(16) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    active_license_plate VARCHAR(16) GENERATED ALWAYS AS (IF(active, license_plate, NULL)) STORED,
    registered_by BIGINT NOT NULL,
    registered_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    registered_from DATE NULL,
    stopped_on DATE NULL,
    KEY ix_vehicle_history (license_plate, stopped_on),
    UNIQUE KEY uq_vehicle_active_plate (active_license_plate),
    KEY ix_vehicle_apartment_active_type (apartment_id, active, vehicle_type),
    CONSTRAINT fk_vehicle_apartment FOREIGN KEY (apartment_id) REFERENCES apartments(id) ON DELETE RESTRICT,
    CONSTRAINT fk_vehicle_user FOREIGN KEY (registered_by) REFERENCES app_users(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS fee_types (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    code VARCHAR(32) NOT NULL UNIQUE,
    name VARCHAR(120) NOT NULL,
    required BOOLEAN NOT NULL DEFAULT TRUE,
    calculation_basis ENUM('PER_M2', 'PER_RESIDENT', 'PER_MOTORCYCLE', 'PER_CAR', 'FIXED', 'EXTERNAL_BILL', 'VOLUNTARY') NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS contribution_campaigns (
    fee_type_id BIGINT NOT NULL PRIMARY KEY,
    start_date DATE NOT NULL,
    end_date DATE NOT NULL,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_contribution_campaign_dates CHECK (end_date >= start_date),
    CONSTRAINT fk_contribution_campaign_fee FOREIGN KEY (fee_type_id) REFERENCES fee_types(id) ON DELETE RESTRICT,
    CONSTRAINT fk_contribution_campaign_user FOREIGN KEY (created_by) REFERENCES app_users(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS fee_rates (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    fee_type_id BIGINT NOT NULL,
    unit_price DECIMAL(15, 2) NOT NULL,
    effective_from DATE NOT NULL,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_fee_rate_start (fee_type_id, effective_from),
    CONSTRAINT chk_fee_rate_nonnegative CHECK (unit_price >= 0),
    CONSTRAINT fk_fee_rate_type FOREIGN KEY (fee_type_id) REFERENCES fee_types(id) ON DELETE RESTRICT,
    CONSTRAINT fk_fee_rate_user FOREIGN KEY (created_by) REFERENCES app_users(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS utility_bills (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    period_year SMALLINT NOT NULL,
    period_month TINYINT UNSIGNED NOT NULL,
    apartment_id BIGINT NOT NULL,
    utility_type ENUM('ELECTRICITY', 'WATER', 'INTERNET') NOT NULL,
    amount DECIMAL(13, 0) NOT NULL,
    provider VARCHAR(100) NOT NULL,
    reference VARCHAR(120) NULL,
    recorded_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uq_utility_bill_period (apartment_id, period_year, period_month, utility_type),
    KEY ix_utility_bill_month (period_year, period_month),
    CONSTRAINT chk_utility_bill_period CHECK (period_year BETWEEN 2000 AND 2200 AND period_month BETWEEN 1 AND 12),
    CONSTRAINT chk_utility_bill_amount CHECK (amount > 0),
    CONSTRAINT fk_utility_bill_apartment FOREIGN KEY (apartment_id) REFERENCES apartments(id) ON DELETE RESTRICT,
    CONSTRAINT fk_utility_bill_user FOREIGN KEY (recorded_by) REFERENCES app_users(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS resident_requests (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    apartment_id BIGINT NOT NULL,
    reporter_name VARCHAR(120) NOT NULL,
    category ENUM('MAINTENANCE', 'CLEANING', 'SECURITY', 'NOISE', 'OTHER') NOT NULL,
    subject VARCHAR(120) NOT NULL,
    description VARCHAR(1500) NOT NULL,
    status ENUM('RECEIVED', 'IN_PROGRESS', 'RESOLVED') NOT NULL DEFAULT 'RECEIVED',
    handling_note VARCHAR(1000) NULL,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    revision BIGINT NOT NULL DEFAULT 1,
    KEY ix_resident_request_status_updated (status, updated_at),
    KEY ix_resident_request_apartment (apartment_id, created_at),
    CONSTRAINT fk_resident_request_apartment FOREIGN KEY (apartment_id) REFERENCES apartments(id) ON DELETE RESTRICT,
    CONSTRAINT fk_resident_request_user FOREIGN KEY (created_by) REFERENCES app_users(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS billing_periods (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    period_year SMALLINT NOT NULL,
    period_month TINYINT NOT NULL,
    issue_date DATE NOT NULL,
    due_date DATE NOT NULL,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    closed BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE KEY uq_billing_month (period_year, period_month),
    CONSTRAINT chk_billing_month CHECK (period_month BETWEEN 1 AND 12),
    CONSTRAINT chk_billing_dates CHECK (due_date >= issue_date),
    CONSTRAINT fk_billing_user FOREIGN KEY (created_by) REFERENCES app_users(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS billing_period_events (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    billing_period_id BIGINT NOT NULL,
    closed BOOLEAN NOT NULL,
    changed_by BIGINT NOT NULL,
    changed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reason VARCHAR(255) NOT NULL,
    INDEX ix_period_event (billing_period_id, id),
    FOREIGN KEY (billing_period_id) REFERENCES billing_periods(id),
    FOREIGN KEY (changed_by) REFERENCES app_users(id)
);

CREATE TABLE IF NOT EXISTS resident_notices (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    billing_period_id BIGINT NOT NULL,
    apartment_id BIGINT NOT NULL,
    apartment_code VARCHAR(20) NOT NULL,
    kind ENUM('FEE_NOTICE', 'DEBT_REMINDER') NOT NULL,
    delivery_key VARCHAR(24) NOT NULL,
    period_snapshot VARCHAR(7) NULL,
    due_date_snapshot DATE NULL,
    body_snapshot MEDIUMTEXT NULL,
    amount DECIMAL(15, 0) NOT NULL,
    sent_by BIGINT NULL,
    sent_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_notice_delivery (billing_period_id, apartment_id, kind, delivery_key),
    KEY ix_notice_apartment_sent (apartment_id, sent_at),
    CONSTRAINT fk_notice_period FOREIGN KEY (billing_period_id) REFERENCES billing_periods(id) ON DELETE RESTRICT,
    CONSTRAINT fk_notice_apartment FOREIGN KEY (apartment_id) REFERENCES apartments(id) ON DELETE RESTRICT,
    CONSTRAINT fk_notice_sender FOREIGN KEY (sent_by) REFERENCES app_users(id) ON DELETE RESTRICT,
    CONSTRAINT chk_notice_amount CHECK (amount > 0)
);

CREATE TABLE IF NOT EXISTS resident_notice_emails (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    notice_id BIGINT NOT NULL,
    recipient_id BIGINT NOT NULL,
    address VARCHAR(254) NOT NULL,
    queued_by BIGINT NOT NULL,
    status ENUM('QUEUED', 'SENDING', 'ACCEPTED', 'FAILED', 'UNKNOWN', 'SIMULATED') NOT NULL DEFAULT 'QUEUED',
    queued_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at TIMESTAMP NULL DEFAULT NULL,
    KEY ix_notice_email_queue (status, id),
    KEY ix_notice_email_recipient (notice_id, recipient_id, status),
    CONSTRAINT fk_notice_email_notice FOREIGN KEY (notice_id) REFERENCES resident_notices(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS emergency_notices (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    message VARCHAR(1000) NOT NULL,
    sent_by BIGINT NOT NULL,
    sender_name VARCHAR(120) NOT NULL,
    sent_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_emergency_sender FOREIGN KEY (sent_by) REFERENCES app_users(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS emergency_notice_recipients (
    notice_id BIGINT NOT NULL,
    recipient_id BIGINT NOT NULL,
    acknowledged_at TIMESTAMP NULL DEFAULT NULL,
    PRIMARY KEY (notice_id, recipient_id),
    KEY ix_emergency_pending (recipient_id, acknowledged_at, notice_id),
    CONSTRAINT fk_emergency_notice FOREIGN KEY (notice_id) REFERENCES emergency_notices(id) ON DELETE CASCADE,
    CONSTRAINT fk_emergency_recipient FOREIGN KEY (recipient_id) REFERENCES app_users(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS reminder_schedule (
    id TINYINT NOT NULL PRIMARY KEY,
    enabled BOOLEAN NOT NULL,
    interval_days TINYINT UNSIGNED NOT NULL,
    last_run DATE NULL,
    CONSTRAINT chk_reminder_schedule CHECK (id = 1 AND interval_days BETWEEN 1 AND 30)
);

CREATE TABLE IF NOT EXISTS charges (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    billing_period_id BIGINT NOT NULL,
    apartment_id BIGINT NOT NULL,
    fee_type_id BIGINT NOT NULL,
    apartment_code_snapshot VARCHAR(20) NULL,
    household_name_snapshot VARCHAR(120) NULL,
    calculation_basis_snapshot ENUM('PER_M2', 'PER_RESIDENT', 'PER_MOTORCYCLE', 'PER_CAR', 'FIXED', 'EXTERNAL_BILL') NOT NULL,
    quantity_snapshot DECIMAL(10, 2) NOT NULL,
    unit_price_snapshot DECIMAL(15, 2) NOT NULL,
    service_move_in_date_snapshot DATE NULL,
    vehicle_days_snapshot INT UNSIGNED NULL,
    amount DECIMAL(15, 0) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_charge_apartment_fee_period (apartment_id, fee_type_id, billing_period_id),
    KEY ix_charge_period (billing_period_id),
    CONSTRAINT chk_charge_amount CHECK (amount >= 0),
    CONSTRAINT fk_charge_period FOREIGN KEY (billing_period_id) REFERENCES billing_periods(id) ON DELETE RESTRICT,
    CONSTRAINT fk_charge_apartment FOREIGN KEY (apartment_id) REFERENCES apartments(id) ON DELETE RESTRICT,
    CONSTRAINT fk_charge_fee FOREIGN KEY (fee_type_id) REFERENCES fee_types(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS payments (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    charge_id BIGINT NOT NULL,
    paid_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    recorded_at TIMESTAMP NULL DEFAULT NULL,
    payer_name VARCHAR(50) NOT NULL,
    amount DECIMAL(15, 0) NOT NULL,
    applied_amount DECIMAL(15, 0) NOT NULL,
    method ENUM('CASH', 'BANK_TRANSFER') NOT NULL,
    reference VARCHAR(120) NULL,
    reference_key VARCHAR(120) GENERATED ALWAYS AS (NULLIF(UPPER(TRIM(reference)), '')) STORED,
    note VARCHAR(500) NULL,
    recorded_by BIGINT NOT NULL,
    UNIQUE KEY uq_payment_reference (reference_key),
    KEY ix_payment_charge (charge_id),
    KEY ix_payment_paid_at (paid_at),
    CONSTRAINT chk_payment_positive CHECK (amount > 0),
    CONSTRAINT chk_payment_applied CHECK (applied_amount >= 0 AND applied_amount <= amount),
    CONSTRAINT fk_payment_charge FOREIGN KEY (charge_id) REFERENCES charges(id) ON DELETE RESTRICT,
    CONSTRAINT fk_payment_user FOREIGN KEY (recorded_by) REFERENCES app_users(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS pending_payment_alerts (
    recipient_id BIGINT NOT NULL,
    payment_id BIGINT NOT NULL,
    PRIMARY KEY (recipient_id, payment_id),
    FOREIGN KEY (recipient_id) REFERENCES app_users(id) ON DELETE CASCADE,
    FOREIGN KEY (payment_id) REFERENCES payments(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS payment_corrections (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    payment_id BIGINT NOT NULL,
    kind ENUM('REFUND', 'VOID', 'ADJUSTMENT') NOT NULL,
    cash_delta DECIMAL(15, 0) NOT NULL,
    allocation_delta DECIMAL(15, 0) NOT NULL,
    effective_date DATE NOT NULL,
    reason VARCHAR(500) NOT NULL,
    recorded_by BIGINT NOT NULL,
    recorded_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    idempotency_key VARCHAR(120) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL UNIQUE,
    KEY ix_correction_payment (payment_id, id),
    KEY ix_correction_effective (effective_date),
    CONSTRAINT fk_correction_payment FOREIGN KEY (payment_id) REFERENCES payments(id) ON DELETE RESTRICT,
    CONSTRAINT fk_correction_user FOREIGN KEY (recorded_by) REFERENCES app_users(id) ON DELETE RESTRICT,
    CONSTRAINT chk_correction_deltas CHECK (
        (kind IN ('REFUND', 'VOID') AND cash_delta < 0 AND allocation_delta BETWEEN cash_delta AND 0)
        OR (kind = 'ADJUSTMENT' AND cash_delta = 0 AND allocation_delta <> 0)
    ),
    CONSTRAINT chk_correction_reason CHECK (CHAR_LENGTH(TRIM(reason)) > 0)
);

CREATE TABLE IF NOT EXISTS payment_reference_locks (
    reference_key VARCHAR(120) NOT NULL PRIMARY KEY
);

CREATE TABLE IF NOT EXISTS contributions (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    fee_type_id BIGINT NOT NULL,
    apartment_id BIGINT NOT NULL,
    received_on DATE NOT NULL,
    amount DECIMAL(15, 0) NOT NULL,
    method ENUM('CASH', 'BANK_TRANSFER') NOT NULL,
    reference VARCHAR(120) NULL,
    reference_key VARCHAR(120) GENERATED ALWAYS AS (
        IF(method = 'BANK_TRANSFER', NULLIF(UPPER(TRIM(reference)), ''), NULL)
    ) STORED,
    note VARCHAR(500) NULL,
    recorded_by BIGINT NOT NULL,
    UNIQUE KEY uq_contribution_reference (reference_key),
    KEY ix_contribution_received_on (received_on),
    KEY ix_contribution_apartment (apartment_id),
    CONSTRAINT chk_contribution_positive CHECK (amount > 0),
    CONSTRAINT fk_contribution_fee FOREIGN KEY (fee_type_id) REFERENCES fee_types(id) ON DELETE RESTRICT,
    CONSTRAINT fk_contribution_apartment FOREIGN KEY (apartment_id) REFERENCES apartments(id) ON DELETE RESTRICT,
    CONSTRAINT fk_contribution_user FOREIGN KEY (recorded_by) REFERENCES app_users(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS bank_transactions (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    reference VARCHAR(120) NOT NULL,
    reference_key VARCHAR(120) GENERATED ALWAYS AS (NULLIF(UPPER(TRIM(reference)), '')) STORED,
    UNIQUE KEY uq_bank_reference (reference_key),
    booked_on DATE NOT NULL,
    amount DECIMAL(15, 0) NOT NULL,
    payer_name VARCHAR(50) NOT NULL,
    description VARCHAR(500) NOT NULL,
    imported_by BIGINT NOT NULL,
    imported_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    payment_id BIGINT NULL UNIQUE,
    contribution_id BIGINT NULL UNIQUE,
    matched_by BIGINT NULL,
    matched_at TIMESTAMP NULL,
    CONSTRAINT chk_bank_amount CHECK (amount > 0),
    CONSTRAINT chk_bank_match_target CHECK (
        (payment_id IS NULL AND contribution_id IS NULL AND matched_by IS NULL AND matched_at IS NULL)
        OR ((payment_id IS NULL) <> (contribution_id IS NULL) AND matched_by IS NOT NULL AND matched_at IS NOT NULL)
    ),
    CONSTRAINT fk_bank_contribution FOREIGN KEY (contribution_id) REFERENCES contributions(id) ON DELETE RESTRICT,
    CONSTRAINT fk_bank_importer FOREIGN KEY (imported_by) REFERENCES app_users(id) ON DELETE RESTRICT,
    CONSTRAINT fk_bank_matcher FOREIGN KEY (matched_by) REFERENCES app_users(id) ON DELETE RESTRICT,
    CONSTRAINT fk_bank_payment FOREIGN KEY (payment_id) REFERENCES payments(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS expenses (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    expense_date DATE NOT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    category VARCHAR(100) NOT NULL,
    description VARCHAR(500) NOT NULL,
    amount DECIMAL(15, 0) NOT NULL,
    recorded_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY ix_expense_date (expense_date),
    CONSTRAINT chk_expense_positive CHECK (amount > 0),
    CONSTRAINT fk_expense_user FOREIGN KEY (recorded_by) REFERENCES app_users(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS expense_history (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    expense_id BIGINT NOT NULL,
    before_date DATE NOT NULL,
    before_category VARCHAR(100) NOT NULL,
    before_description VARCHAR(500) NOT NULL,
    before_amount DECIMAL(15, 0) NOT NULL,
    after_date DATE NOT NULL,
    after_category VARCHAR(100) NOT NULL,
    after_description VARCHAR(500) NOT NULL,
    after_amount DECIMAL(15, 0) NOT NULL,
    edited_by BIGINT NOT NULL,
    edited_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY ix_expense_history (expense_id, id),
    FOREIGN KEY (expense_id) REFERENCES expenses(id) ON DELETE RESTRICT,
    FOREIGN KEY (edited_by) REFERENCES app_users(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS transfer_submissions (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    charge_id BIGINT NOT NULL,
    submitted_by BIGINT NOT NULL,
    payer_name VARCHAR(50) NOT NULL,
    transferred_on DATE NOT NULL,
    amount DECIMAL(15, 0) NOT NULL,
    reference VARCHAR(120) NOT NULL,
    status ENUM('PENDING', 'CONFIRMED', 'REJECTED') NOT NULL DEFAULT 'PENDING',
    active_reference VARCHAR(120) GENERATED ALWAYS AS (IF(status = 'REJECTED', NULL, reference)) STORED,
    submitted_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_at TIMESTAMP NULL,
    reviewed_by BIGINT NULL,
    review_note VARCHAR(500) NULL,
    payment_id BIGINT NULL UNIQUE,
    UNIQUE KEY uq_transfer_active_charge_reference (charge_id, active_reference),
    KEY ix_transfer_status (status, submitted_at),
    CONSTRAINT chk_transfer_amount CHECK (amount > 0),
    CONSTRAINT chk_transfer_review CHECK (
        (status = 'PENDING' AND reviewed_at IS NULL AND reviewed_by IS NULL AND review_note IS NULL AND payment_id IS NULL)
        OR (status = 'CONFIRMED' AND reviewed_at IS NOT NULL AND reviewed_by IS NOT NULL AND review_note IS NULL AND payment_id IS NOT NULL)
        OR (status = 'REJECTED' AND reviewed_at IS NOT NULL AND reviewed_by IS NOT NULL AND review_note IS NOT NULL AND payment_id IS NULL)
    ),
    CONSTRAINT fk_transfer_charge FOREIGN KEY (charge_id) REFERENCES charges(id) ON DELETE RESTRICT,
    CONSTRAINT fk_transfer_submitter FOREIGN KEY (submitted_by) REFERENCES app_users(id) ON DELETE RESTRICT,
    CONSTRAINT fk_transfer_reviewer FOREIGN KEY (reviewed_by) REFERENCES app_users(id) ON DELETE RESTRICT,
    CONSTRAINT fk_transfer_payment FOREIGN KEY (payment_id) REFERENCES payments(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS apartment_credits (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    apartment_id BIGINT NOT NULL,
    source_payment_id BIGINT NOT NULL UNIQUE,
    amount DECIMAL(15, 0) NOT NULL,
    remaining_amount DECIMAL(15, 0) NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY ix_credit_apartment_balance (apartment_id, remaining_amount),
    CONSTRAINT chk_credit_amount CHECK (amount > 0 AND remaining_amount >= 0 AND remaining_amount <= amount),
    CONSTRAINT fk_credit_apartment FOREIGN KEY (apartment_id) REFERENCES apartments(id) ON DELETE RESTRICT,
    CONSTRAINT fk_credit_payment FOREIGN KEY (source_payment_id) REFERENCES payments(id) ON DELETE RESTRICT
);

CREATE TABLE IF NOT EXISTS credit_applications (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    credit_id BIGINT NOT NULL,
    charge_id BIGINT NOT NULL,
    amount DECIMAL(15, 0) NOT NULL,
    applied_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_credit_charge (credit_id, charge_id),
    CONSTRAINT chk_credit_application_positive CHECK (amount > 0),
    CONSTRAINT fk_credit_application_credit FOREIGN KEY (credit_id) REFERENCES apartment_credits(id) ON DELETE RESTRICT,
    CONSTRAINT fk_credit_application_charge FOREIGN KEY (charge_id) REFERENCES charges(id) ON DELETE RESTRICT
);
