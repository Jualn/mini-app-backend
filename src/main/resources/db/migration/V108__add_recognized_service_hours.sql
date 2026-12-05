CREATE TABLE service_item (
    id CHAR(36) PRIMARY KEY,
    organization_id CHAR(36) NOT NULL COMMENT 'Permanent organization of origin',
    category VARCHAR(20) NOT NULL COMMENT 'VOLUNTEERING or DUTY_SERVICE',
    title VARCHAR(200) NOT NULL,
    activity_id BIGINT UNSIGNED NULL COMMENT 'Source Activity only for volunteering',
    status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME(6) NOT NULL COMMENT 'UTC instant',
    created_by BIGINT UNSIGNED NOT NULL COMMENT 'Operator User',
    INDEX idx_service_item_organization (organization_id, created_at, id),
    CONSTRAINT ck_service_item_category CHECK (
        category IN ('VOLUNTEERING', 'DUTY_SERVICE') AND (activity_id IS NULL OR category = 'VOLUNTEERING')),
    CONSTRAINT ck_service_item_status CHECK (status IN ('ACTIVE', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Service item and permanent organization of origin';

CREATE TABLE service_session (
    id CHAR(36) PRIMARY KEY,
    item_id CHAR(36) NOT NULL,
    title VARCHAR(200) NOT NULL,
    occurred_from DATE NOT NULL COMMENT 'Shanghai service day or first day of source period',
    occurred_through DATE NOT NULL COMMENT 'Shanghai service day or last day of source period',
    source_ordinal VARCHAR(200) NULL COMMENT 'Source ordinal when exact service day is unavailable',
    attendance_mode VARCHAR(16) NOT NULL COMMENT 'FIXED, CHECK_IN_OUT or MANUAL',
    fixed_minutes INT NULL COMMENT 'Preset duration in minutes for FIXED',
    starts_at DATETIME(6) NULL COMMENT 'UTC instant at start of check-in window',
    ends_at DATETIME(6) NULL COMMENT 'UTC instant at end of attendance window',
    status VARCHAR(10) NOT NULL DEFAULT 'ACTIVE',
    created_by BIGINT UNSIGNED NOT NULL COMMENT 'Operator User',
    INDEX idx_service_session_item (item_id, occurred_from, id),
    CONSTRAINT fk_service_session_item FOREIGN KEY (item_id) REFERENCES service_item(id),
    CONSTRAINT ck_service_session_dates CHECK (occurred_from <= occurred_through
        AND (source_ordinal IS NOT NULL OR occurred_from = occurred_through)),
    CONSTRAINT ck_service_session_rule CHECK (
        (attendance_mode = 'FIXED' AND fixed_minutes IS NOT NULL AND fixed_minutes > 0 AND starts_at IS NULL AND ends_at IS NULL)
        OR (attendance_mode = 'CHECK_IN_OUT' AND fixed_minutes IS NULL AND starts_at IS NOT NULL AND ends_at > starts_at)
        OR (attendance_mode = 'MANUAL' AND fixed_minutes IS NULL AND starts_at IS NULL AND ends_at IS NULL)),
    CONSTRAINT ck_service_session_status CHECK (status IN ('ACTIVE', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Occurrence and attendance method of each service session';

CREATE TABLE service_participant (
    session_id CHAR(36) NOT NULL,
    person_id CHAR(36) NOT NULL COMMENT 'Permanent Person identity',
    display_name VARCHAR(200) NOT NULL COMMENT 'Person name retained at assignment or entry',
    source VARCHAR(24) NOT NULL COMMENT 'Roster, Activity registration, manual, proposal or import',
    registration_id BIGINT UNSIGNED NULL COMMENT 'Original verified Activity registration evidence',
    assigned_by BIGINT UNSIGNED NOT NULL COMMENT 'Operator User',
    state VARCHAR(10) NOT NULL COMMENT 'Assignment and recognition state',
    check_in_at DATETIME(6) NULL COMMENT 'UTC instant accepted by server',
    check_out_at DATETIME(6) NULL COMMENT 'UTC instant accepted by server',
    absent_by BIGINT UNSIGNED NULL COMMENT 'User making an absence decision',
    absent_at DATETIME(6) NULL COMMENT 'UTC instant of absence decision',
    absence_reason VARCHAR(2000) NULL COMMENT 'Reason supporting absence decision',
    version BIGINT NOT NULL DEFAULT 1,
    PRIMARY KEY (session_id, person_id),
    INDEX idx_service_participant_person (person_id, session_id),
    CONSTRAINT fk_service_participant_session FOREIGN KEY (session_id) REFERENCES service_session(id),
    CONSTRAINT ck_service_participant_state CHECK (state IN ('ASSIGNED', 'REMOVED', 'ABSENT', 'EFFECTIVE', 'REVOKED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='One Person per session with preserved roster and attendance evidence';

CREATE TABLE service_record (
    id CHAR(36) PRIMARY KEY,
    session_id CHAR(36) NOT NULL,
    person_id CHAR(36) NOT NULL COMMENT 'Permanent Person identity, identical to participation owner',
    source VARCHAR(16) NOT NULL COMMENT 'Recognition source',
    state VARCHAR(10) NOT NULL COMMENT 'EFFECTIVE or terminal REVOKED',
    minutes INT NULL COMMENT 'Current effective minutes',
    version BIGINT NOT NULL DEFAULT 1,
    rule_version VARCHAR(32) NOT NULL COMMENT 'Scoring rule at first recognition',
    recognized_at DATETIME(6) NOT NULL COMMENT 'UTC instant of first recognition',
    UNIQUE KEY uk_service_record_participant (session_id, person_id),
    INDEX idx_service_record_person (person_id, session_id),
    CONSTRAINT fk_service_record_participant FOREIGN KEY (session_id, person_id)
        REFERENCES service_participant(session_id, person_id),
    CONSTRAINT ck_service_record_minutes CHECK (
        (state = 'EFFECTIVE' AND minutes IS NOT NULL AND minutes > 0) OR (state = 'REVOKED' AND minutes IS NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='One recognized fact per session and Person, including revoked identities';

CREATE TABLE service_record_revision (
    record_id CHAR(36) NOT NULL,
    version BIGINT NOT NULL,
    action VARCHAR(10) NOT NULL COMMENT 'RECOGNIZE, CORRECT or REVOKE',
    actor_user_id BIGINT UNSIGNED NOT NULL COMMENT 'User deciding the revision',
    acted_at DATETIME(6) NOT NULL COMMENT 'UTC decision instant',
    minutes INT NULL COMMENT 'Effective duration after the decision',
    reason VARCHAR(2000) NULL,
    proposal_id CHAR(36) NULL COMMENT 'Source proposal when applicable',
    import_id CHAR(36) NULL COMMENT 'Source committed import when applicable',
    PRIMARY KEY (record_id, version),
    CONSTRAINT fk_service_revision_record FOREIGN KEY (record_id) REFERENCES service_record(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Append-only recognition and correction decisions';

CREATE TABLE service_command (
    actor_user_id BIGINT UNSIGNED NOT NULL,
    actor_type VARCHAR(8) CHARACTER SET ascii NOT NULL COMMENT 'ADMIN or USER',
    operation VARCHAR(36) CHARACTER SET ascii NOT NULL COMMENT 'Service write operation',
    target VARCHAR(128) NOT NULL COMMENT 'Operation target or empty for collection creation',
    idempotency_key VARCHAR(128) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    fingerprint CHAR(64) CHARACTER SET ascii NOT NULL COMMENT 'SHA-256 of canonical request content',
    response JSON NULL COMMENT 'Original successful representation',
    PRIMARY KEY (actor_user_id, actor_type, operation, target, idempotency_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Transactional replay receipts for service writes';

CREATE TABLE service_report (
    id CHAR(36) PRIMARY KEY,
    organization_id CHAR(36) NOT NULL COMMENT 'Organization used to establish report population',
    record_basis VARCHAR(24) NOT NULL COMMENT 'Origin organization or complete Person history',
    specification JSON NOT NULL COMMENT 'Immutable report metadata and original criteria',
    generated_by BIGINT UNSIGNED NOT NULL COMMENT 'User requesting the snapshot'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Immutable service points report metadata';

CREATE TABLE service_report_row (
    report_id CHAR(36) NOT NULL,
    report_position INT NOT NULL COMMENT 'Stable position in the snapshot',
    representation JSON NOT NULL COMMENT 'Person, scoring results and omission count at generation',
    PRIMARY KEY (report_id, report_position),
    CONSTRAINT fk_service_report_row_report FOREIGN KEY (report_id) REFERENCES service_report(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Immutable service points report rows';

CREATE TABLE service_proposal (
    id CHAR(36) PRIMARY KEY,
    person_id CHAR(36) NOT NULL COMMENT 'Permanent Person subject',
    organization_id CHAR(36) NOT NULL COMMENT 'Original organization of submission',
    submitted_user_id BIGINT UNSIGNED NOT NULL COMMENT 'Submitting User at the time of submission',
    submitted_binding_id CHAR(36) NOT NULL COMMENT 'Original trusted User to Person binding',
    membership_id CHAR(36) NOT NULL COMMENT 'Original verified organization membership cycle',
    status VARCHAR(10) NOT NULL COMMENT 'PENDING, APPROVED, REJECTED or CLOSED',
    submitted_at DATETIME(6) NOT NULL COMMENT 'UTC submission instant',
    submission JSON NOT NULL COMMENT 'Original immutable proposal payload',
    resolution JSON NULL COMMENT 'Original immutable decision and optional recognized record',
    notification_outcome VARCHAR(24) NULL COMMENT 'Durable service decision notification delivery or skip outcome',
    display_name VARCHAR(200) NOT NULL COMMENT 'Person name at submission',
    target_fingerprint CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Canonical service fact under review',
    pending_slot TINYINT GENERATED ALWAYS AS (CASE WHEN status = 'PENDING' THEN 1 ELSE NULL END) STORED,
    INDEX idx_service_proposal_person (person_id, submitted_at, id),
    INDEX idx_service_proposal_organization (organization_id, status, submitted_at, id),
    UNIQUE KEY uk_service_proposal_pending (person_id, target_fingerprint, pending_slot),
    CONSTRAINT ck_service_proposal_state CHECK ((status = 'PENDING' AND resolution IS NULL)
        OR (status IN ('APPROVED', 'REJECTED', 'CLOSED') AND resolution IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Service duration proposals with original Person, submission and decision evidence';

ALTER TABLE media_point_file
    ADD COLUMN proposal_id CHAR(36) COLLATE utf8mb4_0900_bin NULL COMMENT 'Service proposal retaining this material',
    ADD COLUMN proposal_binding_id CHAR(36) COLLATE utf8mb4_0900_bin NULL COMMENT 'Trusted binding at material preparation',
    ADD CONSTRAINT fk_point_material_service_proposal FOREIGN KEY (proposal_id) REFERENCES service_proposal(id),
    DROP CHECK media_point_file_chk_5,
    ADD CONSTRAINT ck_point_material_owner CHECK (
        (state = 'BOUND' AND (application_id IS NULL) <> (proposal_id IS NULL) AND unbound_expires_at IS NULL)
        OR (state <> 'BOUND' AND application_id IS NULL AND proposal_id IS NULL));

ALTER TABLE media_point_access_audit
    MODIFY COLUMN application_id BIGINT UNSIGNED NULL COMMENT 'Historical integer points application',
    ADD COLUMN proposal_id CHAR(36) COLLATE utf8mb4_0900_bin NULL COMMENT 'Service proposal authorizing access',
    ADD CONSTRAINT fk_point_access_service_proposal FOREIGN KEY (proposal_id) REFERENCES service_proposal(id);

CREATE TABLE service_import (
    id CHAR(36) PRIMARY KEY,
    organization_id CHAR(36) NOT NULL COMMENT 'Original importing organization',
    format VARCHAR(20) NOT NULL COMMENT 'STANDARD, LEGACY_VOLUNTEERING or LEGACY_DUTY',
    version BIGINT NOT NULL,
    status VARCHAR(10) NOT NULL COMMENT 'PREVIEW or COMMITTED',
    expires_at DATETIME(6) NOT NULL COMMENT 'UTC deadline for preview and unresolved rows',
    row_count INT NOT NULL COMMENT 'Number of original detail candidates or anomalies',
    issued_by BIGINT UNSIGNED NOT NULL COMMENT 'User preparing the preview'
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Short-lived import baseline and committed provenance';

CREATE TABLE service_import_row (
    import_id CHAR(36) NOT NULL,
    row_id CHAR(36) NOT NULL,
    source_position INT NOT NULL COMMENT 'Stable workbook order for pagination',
    representation JSON NOT NULL COMMENT 'Preview fields and original worksheet location',
    student_number BLOB NULL COMMENT 'Encrypted original standard-format identifier for revalidation',
    manually_matched BOOLEAN NOT NULL COMMENT 'Person selected by a scoped administrator',
    PRIMARY KEY (import_id, source_position),
    UNIQUE KEY uk_service_import_row (import_id, row_id),
    CONSTRAINT fk_service_import_row FOREIGN KEY (import_id) REFERENCES service_import(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Original service import worksheet row or cell candidates';

CREATE TABLE service_import_source (
    source_fingerprint CHAR(64) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    record_id CHAR(36) NOT NULL,
    import_id CHAR(36) NOT NULL,
    row_id CHAR(36) NOT NULL,
    CONSTRAINT fk_service_import_source_record FOREIGN KEY (record_id) REFERENCES service_record(id),
    CONSTRAINT fk_service_import_source_row FOREIGN KEY (import_id, row_id) REFERENCES service_import_row(import_id, row_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Permanent individual import provenance and exact duplicate evidence';
