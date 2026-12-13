CREATE TABLE IF NOT EXISTS access_cards (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    apartment_id BIGINT NOT NULL,
    code VARCHAR(40) NOT NULL UNIQUE,
    status ENUM('ACTIVE', 'LOST', 'RETURNED', 'LOCKED') NOT NULL DEFAULT 'ACTIVE',
    changed_by BIGINT NOT NULL,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    FOREIGN KEY (apartment_id) REFERENCES apartments(id),
    FOREIGN KEY (changed_by) REFERENCES app_users(id),
    CHECK (CHAR_LENGTH(TRIM(code)) > 0)
);

CREATE TABLE IF NOT EXISTS contractors (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    service VARCHAR(100) NOT NULL,
    phone VARCHAR(20) NULL,
    created_by BIGINT NOT NULL,
    UNIQUE KEY uq_contractor_service (name, service),
    FOREIGN KEY (created_by) REFERENCES app_users(id),
    CHECK (CHAR_LENGTH(TRIM(name)) > 0 AND CHAR_LENGTH(TRIM(service)) > 0)
);

CREATE TABLE IF NOT EXISTS contractor_expenses (
    expense_id BIGINT NOT NULL PRIMARY KEY,
    contractor_id BIGINT NOT NULL,
    linked_by BIGINT NOT NULL,
    linked_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (expense_id) REFERENCES expenses(id),
    FOREIGN KEY (contractor_id) REFERENCES contractors(id),
    FOREIGN KEY (linked_by) REFERENCES app_users(id)
);
