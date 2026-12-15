CREATE TABLE activity_management (
 activity_id BIGINT UNSIGNED PRIMARY KEY,
 organization_id CHAR(36) NULL COMMENT 'Null for platform-owned activities',
 visibility VARCHAR(16) NOT NULL,
 management JSON NOT NULL,
 participation_plan JSON NULL,
 unit_names JSON NOT NULL,
 item_id CHAR(36) NULL,
 UNIQUE KEY uk_activity_item (item_id),
 KEY ix_management_org (organization_id,activity_id),
 CONSTRAINT fk_activity_management FOREIGN KEY (activity_id) REFERENCES activity(id),
 CONSTRAINT fk_activity_item FOREIGN KEY (item_id) REFERENCES service_item(id),
 CONSTRAINT ck_management_visibility CHECK (visibility IN ('PUBLIC','ORGANIZATION','PERSONS'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Immutable activity owner and published participation item';

CREATE TABLE activity_session_binding (
 activity_id BIGINT UNSIGNED NOT NULL,
 session_key VARCHAR(64) NOT NULL,
 session_id CHAR(36) NOT NULL,
 capacity INT NULL,
 PRIMARY KEY(activity_id,session_key),
 UNIQUE KEY uk_activity_session (session_id),
 CONSTRAINT fk_binding_activity FOREIGN KEY (activity_id) REFERENCES activity_management(activity_id),
 CONSTRAINT fk_binding_session FOREIGN KEY (session_id) REFERENCES service_session(id),
 CONSTRAINT ck_binding_capacity CHECK (capacity>0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Stable per-activity session keys and capacity';
