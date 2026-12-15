ALTER TABLE service_item
 ADD COLUMN credit JSON NULL COMMENT 'Explicit item credit selection, null for legacy evidence',
 ADD COLUMN credit_version BIGINT NOT NULL DEFAULT 1;

ALTER TABLE points_service_entry
 ADD COLUMN project VARCHAR(55) NULL COMMENT 'Null retains the original service category',
 ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE,
 ADD COLUMN binding_version BIGINT NOT NULL DEFAULT 1;

CREATE TABLE service_credit_preview (
 id CHAR(36) PRIMARY KEY,
 item_id CHAR(36) NOT NULL,
 actor BIGINT NOT NULL,
 proposal JSON NOT NULL,
 impact JSON NOT NULL,
 evidence_digest CHAR(64) NOT NULL,
 expires_at DATETIME(6) NOT NULL,
 applied_at DATETIME(6) NULL,
 KEY ix_credit_item (item_id,expires_at),
 CONSTRAINT fk_credit_preview_item FOREIGN KEY (item_id) REFERENCES service_item(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Service credit review and single-use decision evidence';
