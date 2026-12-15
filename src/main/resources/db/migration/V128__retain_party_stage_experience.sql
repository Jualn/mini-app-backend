ALTER TABLE person_profile ADD COLUMN admission_year SMALLINT NULL COMMENT 'Declared admission year only',
 ADD CONSTRAINT ck_person_admission CHECK (admission_year BETWEEN 1000 AND 9999);

CREATE TABLE person_stage_experience (
    id CHAR(36) PRIMARY KEY,
    person_id CHAR(36) NOT NULL,
    stage_id VARCHAR(64) NOT NULL,
    cohort_id CHAR(36) NULL,
    effective_on DATE NULL COMMENT 'NULL preserves unknown legacy start',
    ended_before DATE NULL COMMENT 'Exclusive Shanghai business date',
    current_slot TINYINT NULL COMMENT '1 for current, NULL for closed',
    UNIQUE KEY uk_stage_current (person_id, current_slot),
    KEY ix_stage_history (person_id, effective_on, id),
    CONSTRAINT fk_stage_cohort FOREIGN KEY (cohort_id) REFERENCES party_cohort(id),
    CONSTRAINT ck_stage_window CHECK (effective_on IS NULL OR ended_before IS NULL OR effective_on < ended_before),
    CONSTRAINT ck_stage_slot CHECK ((current_slot IS NULL AND ended_before IS NOT NULL)
        OR (current_slot IS NOT NULL AND current_slot=1 AND ended_before IS NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Person development history independent of memberships';

INSERT INTO person_stage_experience(id,person_id,stage_id,current_slot)
SELECT current_record_id,person_id,stage_id,1 FROM person_fact_current
 WHERE identity_verification='VERIFIED' AND identity_presence='RECORDED' AND identity_status='ACTIVE';

CREATE TABLE person_training_change (
    id CHAR(36) PRIMARY KEY,
    person_id CHAR(36) NOT NULL,
    actor BIGINT NOT NULL,
    changed_at DATETIME(6) NOT NULL,
    before_json JSON NOT NULL,
    after_json JSON NOT NULL,
    KEY ix_training_person (person_id, changed_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Before and after training and admission corrections';
