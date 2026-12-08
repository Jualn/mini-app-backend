CREATE TABLE points_classification_decision (
    id CHAR(36) PRIMARY KEY,
    plan_id CHAR(36) NOT NULL,
    person_id CHAR(36) NOT NULL,
    activity_id BIGINT NOT NULL,
    occurred_from DATE NOT NULL,
    occurred_through DATE NOT NULL,
    project VARCHAR(20) NOT NULL,
    actor_user_id BIGINT NOT NULL,
    decided_at DATETIME(6) NOT NULL,
    reason VARCHAR(2000) NOT NULL,
    evidence JSON NOT NULL,
    UNIQUE KEY uk_points_classification_group (plan_id, person_id, activity_id, occurred_from, occurred_through),
    CONSTRAINT fk_points_classification_plan FOREIGN KEY (plan_id) REFERENCES points_plan(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
