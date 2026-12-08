CREATE TABLE points_service_entry (
    id CHAR(36) PRIMARY KEY,
    plan_id CHAR(36) NOT NULL,
    revision_id CHAR(36) NOT NULL,
    record_id CHAR(36) NOT NULL,
    UNIQUE KEY uk_points_service_entry_fact (plan_id, record_id),
    KEY idx_points_service_entry_record (record_id),
    CONSTRAINT fk_points_service_entry_plan FOREIGN KEY (plan_id) REFERENCES points_plan(id),
    CONSTRAINT fk_points_service_entry_revision FOREIGN KEY (revision_id) REFERENCES points_plan_revision(id),
    CONSTRAINT fk_points_service_entry_record FOREIGN KEY (record_id) REFERENCES service_record(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
