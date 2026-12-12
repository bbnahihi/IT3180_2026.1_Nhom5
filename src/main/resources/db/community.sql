CREATE TABLE IF NOT EXISTS maintenance_ratings (
    request_id BIGINT NOT NULL PRIMARY KEY,
    rated_by BIGINT NOT NULL,
    stars TINYINT NOT NULL CHECK (stars BETWEEN 1 AND 5),
    feedback VARCHAR(500) NOT NULL,
    rated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (request_id) REFERENCES resident_requests(id),
    FOREIGN KEY (rated_by) REFERENCES app_users(id)
);

CREATE TABLE IF NOT EXISTS overnight_guests (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    apartment_id BIGINT NOT NULL,
    registered_by BIGINT NOT NULL,
    guest_name VARCHAR(120) NOT NULL,
    arrival DATE NOT NULL,
    departure DATE NOT NULL,
    status ENUM('PENDING','APPROVED','REJECTED') NOT NULL DEFAULT 'PENDING',
    registered_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reviewed_by BIGINT NULL,
    reviewed_at TIMESTAMP NULL,
    CHECK (departure > arrival),
    FOREIGN KEY (apartment_id) REFERENCES apartments(id),
    FOREIGN KEY (registered_by) REFERENCES app_users(id),
    FOREIGN KEY (reviewed_by) REFERENCES app_users(id)
);

CREATE TABLE IF NOT EXISTS community_polls (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    question VARCHAR(240) NOT NULL,
    created_by BIGINT NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    closed_by BIGINT NULL,
    closed_at TIMESTAMP NULL,
    FOREIGN KEY (created_by) REFERENCES app_users(id),
    FOREIGN KEY (closed_by) REFERENCES app_users(id)
);

CREATE TABLE IF NOT EXISTS community_poll_options (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    poll_id BIGINT NOT NULL,
    label VARCHAR(120) NOT NULL,
    UNIQUE KEY uq_community_option (poll_id, id),
    FOREIGN KEY (poll_id) REFERENCES community_polls(id)
);

CREATE TABLE IF NOT EXISTS community_votes (
    poll_id BIGINT NOT NULL,
    apartment_id BIGINT NOT NULL,
    option_id BIGINT NOT NULL,
    voted_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (poll_id, apartment_id),
    FOREIGN KEY (poll_id, option_id) REFERENCES community_poll_options(poll_id, id),
    FOREIGN KEY (apartment_id) REFERENCES apartments(id)
);
