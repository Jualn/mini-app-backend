CREATE TABLE party_cohort (
    id CHAR(36) PRIMARY KEY,
    organization_id CHAR(36) NOT NULL,
    stage_id VARCHAR(64) NOT NULL,
    cohort_number INT NOT NULL,
    starts_on DATE NULL COMMENT 'Optional cohort date, independent of individual experience',
    created_by BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    key_digest CHAR(64) NOT NULL COMMENT 'HMAC of the creation key, never its plaintext',
    UNIQUE KEY uk_cohort_number (organization_id, stage_id, cohort_number),
    UNIQUE KEY uk_cohort_command (organization_id, created_by, key_digest),
    CONSTRAINT chk_cohort_positive CHECK (cohort_number > 0),
    CONSTRAINT fk_cohort_org FOREIGN KEY (organization_id) REFERENCES person_organization(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Organization training cohorts and immutable creation receipts';
