CREATE TABLE points_competition_edition (
    id CHAR(36) PRIMARY KEY,
    organization_id CHAR(36) NOT NULL,
    identity_key CHAR(64) NOT NULL,
    representation JSON NOT NULL,
    UNIQUE KEY uk_points_competition_edition (organization_id, identity_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE points_competition_claim (
    id CHAR(36) PRIMARY KEY,
    organization_id CHAR(36) NOT NULL,
    person_id CHAR(36) NOT NULL,
    status VARCHAR(8) NOT NULL,
    version BIGINT NOT NULL,
    submitted_at DATETIME(6) NOT NULL,
    representation JSON NOT NULL,
    notification_status VARCHAR(24) NULL,
    KEY idx_points_competition_claim_person (person_id, submitted_at, id),
    KEY idx_points_competition_claim_org (organization_id, submitted_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE points_competition_record (
    id CHAR(36) PRIMARY KEY,
    edition_id CHAR(36) NOT NULL,
    organization_id CHAR(36) NOT NULL,
    person_id CHAR(36) NOT NULL,
    occurred_on DATE NOT NULL,
    version BIGINT NOT NULL,
    representation JSON NOT NULL,
    UNIQUE KEY uk_points_competition_person_edition (edition_id, person_id),
    KEY idx_points_competition_record_org (organization_id, occurred_on, id),
    CONSTRAINT fk_points_competition_edition FOREIGN KEY (edition_id) REFERENCES points_competition_edition(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE points_competition_decision (
    record_id CHAR(36) NOT NULL,
    version BIGINT NOT NULL,
    representation JSON NOT NULL,
    PRIMARY KEY (record_id, version),
    CONSTRAINT fk_points_competition_record FOREIGN KEY (record_id) REFERENCES points_competition_record(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE points_competition_entry (
    id CHAR(36) PRIMARY KEY,
    plan_id CHAR(36) NOT NULL,
    revision_id CHAR(36) NOT NULL,
    record_id CHAR(36) NOT NULL,
    claim_id CHAR(36) NOT NULL,
    UNIQUE KEY uk_points_competition_entry (plan_id, record_id),
    CONSTRAINT fk_points_competition_entry_plan FOREIGN KEY (plan_id) REFERENCES points_plan(id),
    CONSTRAINT fk_points_competition_entry_revision FOREIGN KEY (revision_id) REFERENCES points_plan_revision(id),
    CONSTRAINT fk_points_competition_entry_record FOREIGN KEY (record_id) REFERENCES points_competition_record(id),
    CONSTRAINT fk_points_competition_entry_claim FOREIGN KEY (claim_id) REFERENCES points_competition_claim(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

ALTER TABLE media_point_file
    ADD COLUMN competition_claim_id CHAR(36) COLLATE utf8mb4_0900_bin NULL,
    ADD CONSTRAINT fk_point_material_competition FOREIGN KEY (competition_claim_id) REFERENCES points_competition_claim(id),
    DROP CHECK ck_point_material_owner,
    ADD CONSTRAINT ck_point_material_owner CHECK (
        (state = 'BOUND' AND (application_id IS NOT NULL) + (proposal_id IS NOT NULL) + (competition_claim_id IS NOT NULL) = 1
            AND unbound_expires_at IS NULL)
        OR (state <> 'BOUND' AND application_id IS NULL AND proposal_id IS NULL AND competition_claim_id IS NULL));

ALTER TABLE media_point_access_audit
    ADD COLUMN competition_claim_id CHAR(36) COLLATE utf8mb4_0900_bin NULL,
    ADD CONSTRAINT fk_point_access_competition FOREIGN KEY (competition_claim_id) REFERENCES points_competition_claim(id);
