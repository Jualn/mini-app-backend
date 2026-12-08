CREATE TABLE points_plan (
    id CHAR(36) PRIMARY KEY,
    organization_id CHAR(36) NOT NULL,
    name VARCHAR(200) NOT NULL,
    status VARCHAR(7) NOT NULL DEFAULT 'ACTIVE',
    version BIGINT NOT NULL DEFAULT 1,
    latest_revision_id CHAR(36) NULL,
    KEY idx_points_plan_organization (organization_id, id),
    CONSTRAINT ck_points_plan_status CHECK (status IN ('ACTIVE', 'RETIRED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

CREATE TABLE points_plan_revision (
    id CHAR(36) PRIMARY KEY,
    plan_id CHAR(36) NOT NULL,
    effective_from DATE NOT NULL,
    policy JSON NOT NULL,
    published_at DATETIME(6) NOT NULL COMMENT 'UTC',
    UNIQUE KEY uk_points_plan_revision_date (plan_id, effective_from),
    CONSTRAINT fk_points_plan_revision_plan FOREIGN KEY (plan_id) REFERENCES points_plan(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
