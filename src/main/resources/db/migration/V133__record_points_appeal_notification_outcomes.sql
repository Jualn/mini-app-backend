CREATE TABLE points_appeal_notification (
    source_key VARCHAR(160) CHARACTER SET ascii COLLATE ascii_bin PRIMARY KEY,
    appeal_id CHAR(36) NOT NULL,
    decision_version BIGINT NOT NULL,
    recipient_user_id BIGINT UNSIGNED NULL COMMENT 'Absent when no trusted binding was available',
    outcome VARCHAR(32) NOT NULL COMMENT 'Local acceptance or reason for skipping; not a delivery receipt',
    notification_id BIGINT UNSIGNED NULL,
    CONSTRAINT fk_appeal_notification_decision FOREIGN KEY (appeal_id,decision_version)
        REFERENCES points_appeal_decision(appeal_id,version),
    CONSTRAINT ck_appeal_notification_outcome CHECK (outcome IN
        ('PENDING','NO_BINDING','BINDING_CHANGED','ACCOUNT_UNAVAILABLE','NOT_AUTHORIZED','CREATED','DUPLICATE','SKIPPED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin COMMENT='Per-recipient terminal appeal notification outcomes';
