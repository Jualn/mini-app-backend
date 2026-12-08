CREATE TABLE learning_task_review_correction (
    id CHAR(36) PRIMARY KEY,
    assignment_id BIGINT NOT NULL,
    submission_id BIGINT NOT NULL,
    decided_at DATETIME(6) NOT NULL,
    representation JSON NOT NULL,
    KEY idx_learning_review_correction_latest (assignment_id, decided_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

ALTER TABLE learning_task_assignment ADD COLUMN latest_review_correction JSON NULL;
