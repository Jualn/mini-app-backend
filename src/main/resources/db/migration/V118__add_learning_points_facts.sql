ALTER TABLE learning_task ADD COLUMN credit_selection JSON NULL;

CREATE TABLE points_learning_entry (
    id CHAR(36) PRIMARY KEY,
    plan_id CHAR(36) NOT NULL,
    revision_id CHAR(36) NOT NULL,
    organization_id CHAR(36) NOT NULL,
    person_id CHAR(36) NOT NULL,
    task_id BIGINT NOT NULL,
    assignment_id BIGINT NOT NULL,
    submission_id BIGINT NOT NULL,
    scope_from DATE NOT NULL,
    scope_through DATE NOT NULL,
    state VARCHAR(16) NOT NULL,
    reason_code VARCHAR(32) NOT NULL,
    status_text VARCHAR(200) NOT NULL,
    posted_at DATETIME(6) NULL,
    updated_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 1,
    UNIQUE KEY uk_points_learning_assignment (plan_id, assignment_id),
    KEY idx_points_learning_person (person_id, plan_id, scope_from),
    CONSTRAINT fk_points_learning_plan FOREIGN KEY (plan_id) REFERENCES points_plan(id),
    CONSTRAINT fk_points_learning_revision FOREIGN KEY (revision_id) REFERENCES points_plan_revision(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
