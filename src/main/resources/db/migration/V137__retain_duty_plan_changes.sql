-- Record only witnessed operations; existing occurrences and plans retain unknown historical cause.
ALTER TABLE duty_plan_occurrence ADD COLUMN skip_reason VARCHAR(32) NULL,
    ADD CONSTRAINT ck_duty_occurrence_skip_reason CHECK (skip_reason IS NULL OR
        (status IN ('CANCELLED','SKIPPED') AND skip_reason IN
         ('MANUAL_CANCEL','PLAN_PAUSED','BEFORE_ACTIVATION','PLAN_ENDED','PLAN_CHANGED')));

CREATE TABLE duty_plan_change_history (
    id CHAR(36) PRIMARY KEY,
    plan_id CHAR(36) NOT NULL,
    actor_user_id BIGINT UNSIGNED NOT NULL,
    changed_at DATETIME(6) NOT NULL,
    previous_version BIGINT NULL,
    version BIGINT NOT NULL,
    change_type VARCHAR(24) NOT NULL,
    summary JSON NOT NULL,
    UNIQUE KEY uk_duty_history_version (plan_id, version),
    INDEX idx_duty_history_time (plan_id, changed_at, id),
    CONSTRAINT fk_duty_history_plan FOREIGN KEY (plan_id) REFERENCES duty_plan(id),
    CONSTRAINT ck_duty_history_version CHECK ((change_type='CREATE' AND previous_version IS NULL AND version=1)
        OR (change_type<>'CREATE' AND previous_version IS NOT NULL AND version=previous_version+1))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
