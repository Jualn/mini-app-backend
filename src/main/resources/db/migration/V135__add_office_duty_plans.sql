CREATE TABLE duty_plan (
    id CHAR(36) PRIMARY KEY,
    organization_id CHAR(36) NOT NULL,
    item_id CHAR(36) NULL,
    status VARCHAR(10) NOT NULL,
    version BIGINT NOT NULL,
    configuration JSON NOT NULL,
    created_at DATETIME(6) NOT NULL,
    created_by BIGINT UNSIGNED NOT NULL,
    UNIQUE KEY uk_duty_plan_item (item_id),
    INDEX idx_duty_plan_org (organization_id, created_at, id),
    CONSTRAINT fk_duty_plan_item FOREIGN KEY (item_id) REFERENCES service_item(id),
    CONSTRAINT ck_duty_plan_status CHECK ((status = 'DRAFT' AND item_id IS NULL)
        OR (status IN ('ACTIVE', 'PAUSED', 'ENDED') AND item_id IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

-- One current logical occurrence per plan/date/slot. A replacement creates a new existing
-- service_session, while the immutable historical association below preserves every prior session.
CREATE TABLE duty_plan_occurrence (
    plan_id CHAR(36) NOT NULL,
    service_date DATE NOT NULL,
    slot_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    location VARCHAR(200) NOT NULL,
    group_name VARCHAR(100) NULL,
    people JSON NOT NULL,
    status VARCHAR(12) NOT NULL,
    exception JSON NULL,
    session_id CHAR(36) NULL,
    PRIMARY KEY (plan_id, service_date, slot_id),
    INDEX idx_duty_occurrence_window (plan_id, service_date, starts_at, slot_id),
    UNIQUE KEY uk_duty_occurrence_session (session_id),
    CONSTRAINT fk_duty_occurrence_plan FOREIGN KEY (plan_id) REFERENCES duty_plan(id),
    CONSTRAINT fk_duty_occurrence_session FOREIGN KEY (session_id) REFERENCES service_session(id),
    CONSTRAINT ck_duty_occurrence_status CHECK (status IN ('SCHEDULED', 'CANCELLED', 'SKIPPED')),
    CONSTRAINT ck_duty_occurrence_time CHECK (starts_at < ends_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE duty_plan_session (
    session_id CHAR(36) PRIMARY KEY,
    plan_id CHAR(36) NOT NULL,
    service_date DATE NOT NULL,
    slot_id VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    starts_at DATETIME(6) NOT NULL,
    ends_at DATETIME(6) NOT NULL,
    location VARCHAR(200) NOT NULL,
    INDEX idx_duty_session_key (plan_id, service_date, slot_id),
    CONSTRAINT fk_duty_session_plan FOREIGN KEY (plan_id) REFERENCES duty_plan(id),
    CONSTRAINT fk_duty_session_session FOREIGN KEY (session_id) REFERENCES service_session(id),
    CONSTRAINT ck_duty_session_time CHECK (starts_at < ends_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE duty_plan_preview (
    id CHAR(36) PRIMARY KEY,
    plan_id CHAR(36) NOT NULL,
    actor_user_id BIGINT UNSIGNED NOT NULL,
    expected_version BIGINT NOT NULL,
    change_document JSON NOT NULL,
    evidence_digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    can_apply BOOLEAN NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    INDEX idx_duty_preview_plan (plan_id, expires_at),
    CONSTRAINT fk_duty_preview_plan FOREIGN KEY (plan_id) REFERENCES duty_plan(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
