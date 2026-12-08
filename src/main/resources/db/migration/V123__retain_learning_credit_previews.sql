CREATE TABLE learning_task_credit_preview (
    id CHAR(36) PRIMARY KEY,
    task_id BIGINT NOT NULL,
    actor_user_id BIGINT NOT NULL,
    task_version BIGINT NOT NULL,
    assignment_fingerprint CHAR(64) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    representation JSON NOT NULL,
    KEY idx_learning_credit_preview_task (task_id, actor_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

ALTER TABLE points_learning_entry ADD COLUMN change_reason VARCHAR(2000) NULL;
