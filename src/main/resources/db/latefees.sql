CREATE TABLE IF NOT EXISTS late_fee_policies (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    fee_type_id BIGINT NOT NULL,
    enabled BOOLEAN NOT NULL,
    auto_on_issue BOOLEAN NOT NULL DEFAULT FALSE,
    grace_days INT NULL,
    annual_percent DECIMAL(9,6) NULL,
    effective_from DATE NULL,
    approval_reference VARCHAR(255) NULL,
    changed_by BIGINT NOT NULL,
    changed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (fee_type_id) REFERENCES fee_types(id),
    FOREIGN KEY (changed_by) REFERENCES app_users(id),
    CHECK (NOT enabled OR (grace_days IS NOT NULL AND grace_days >= 0
        AND annual_percent IS NOT NULL AND annual_percent > 0 AND annual_percent <= 100
        AND effective_from IS NOT NULL AND approval_reference IS NOT NULL AND TRIM(approval_reference) <> ''))
);

CREATE TABLE IF NOT EXISTS late_fee_decisions (
    source_charge_id BIGINT NOT NULL PRIMARY KEY,
    policy_id BIGINT NOT NULL,
    due_date DATE NOT NULL,
    as_of_date DATE NOT NULL,
    principal DECIMAL(15,0) NOT NULL,
    interest_days INT NOT NULL,
    interest_amount DECIMAL(20,0) NOT NULL,
    posted_charge_id BIGINT NULL UNIQUE,
    waiver_reason VARCHAR(255) NULL,
    decided_by BIGINT NOT NULL,
    automatic BOOLEAN NOT NULL DEFAULT FALSE,
    decided_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    FOREIGN KEY (source_charge_id) REFERENCES charges(id),
    FOREIGN KEY (policy_id) REFERENCES late_fee_policies(id),
    FOREIGN KEY (posted_charge_id) REFERENCES charges(id),
    FOREIGN KEY (decided_by) REFERENCES app_users(id),
    CHECK (principal > 0 AND interest_days > 0 AND interest_amount > 0 AND as_of_date > due_date),
    CHECK ((posted_charge_id IS NOT NULL AND posted_charge_id <> source_charge_id AND waiver_reason IS NULL)
        OR (posted_charge_id IS NULL AND waiver_reason IS NOT NULL AND TRIM(waiver_reason) <> ''))
);
