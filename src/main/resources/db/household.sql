CREATE TABLE IF NOT EXISTS household_accounts (
    user_id BIGINT NOT NULL PRIMARY KEY,
    resident_id BIGINT NULL,
    created_by BIGINT NULL,
    linked_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    revoked_at TIMESTAMP NULL,
    current_resident_id BIGINT GENERATED ALWAYS AS (IF(revoked_at IS NULL, resident_id, NULL)) STORED UNIQUE,
    CHECK (resident_id IS NOT NULL OR revoked_at IS NOT NULL),
    FOREIGN KEY (user_id) REFERENCES app_users(id) ON DELETE CASCADE,
    FOREIGN KEY (resident_id) REFERENCES residents(id) ON DELETE RESTRICT,
    FOREIGN KEY (created_by) REFERENCES app_users(id) ON DELETE SET NULL
);

INSERT INTO household_accounts(user_id, resident_id)
SELECT r.user_id, r.resident_id FROM account_recovery r
JOIN app_users u ON u.id = r.user_id AND u.role = 'RESIDENT'
LEFT JOIN household_accounts h ON h.user_id = r.user_id
WHERE h.user_id IS NULL;

CREATE TABLE IF NOT EXISTS household_handovers (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    apartment_id BIGINT NOT NULL,
    previous_head_id BIGINT NOT NULL,
    new_head_id BIGINT NOT NULL,
    recipient_id BIGINT NOT NULL,
    changed_by BIGINT NOT NULL,
    changed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_payment BIGINT NOT NULL,
    last_contribution BIGINT NOT NULL,
    last_notice BIGINT NOT NULL,
    KEY ix_handover_apartment (apartment_id, id),
    FOREIGN KEY (apartment_id) REFERENCES apartments(id),
    FOREIGN KEY (previous_head_id) REFERENCES residents(id),
    FOREIGN KEY (new_head_id) REFERENCES residents(id),
    FOREIGN KEY (recipient_id) REFERENCES app_users(id),
    FOREIGN KEY (changed_by) REFERENCES app_users(id)
);
