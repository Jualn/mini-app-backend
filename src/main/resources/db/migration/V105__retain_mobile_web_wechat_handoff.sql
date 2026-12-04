ALTER TABLE mobile_web_invitation ADD COLUMN revoked_at DATETIME(6) NULL COMMENT 'UTC';

CREATE TABLE mobile_web_wechat_handoff (
    id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT UNSIGNED NOT NULL,
    person_id CHAR(36) COLLATE utf8mb4_0900_bin NOT NULL,
    previous_openid VARCHAR(64) NULL,
    applied_openid VARCHAR(64) NOT NULL,
    applied_at DATETIME(6) NOT NULL COMMENT 'UTC',
    restored_at DATETIME(6) NULL COMMENT 'UTC',
    INDEX ix_mobile_web_wechat_handoff_user (user_id, id),
    CONSTRAINT fk_mobile_web_handoff_user FOREIGN KEY (user_id) REFERENCES user_profile(id),
    CONSTRAINT fk_mobile_web_handoff_person FOREIGN KEY (person_id) REFERENCES person_profile(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
