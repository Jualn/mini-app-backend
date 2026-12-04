-- Transitional login credentials. The permanent business identity remains user_profile.id.
ALTER TABLE user_profile
    MODIFY COLUMN openid VARCHAR(64) NULL COMMENT '当前小程序 OpenID（未接续的 Web 账号可为空）';

CREATE TABLE mobile_web_invitation (
    person_id CHAR(36) COLLATE utf8mb4_0900_bin NOT NULL PRIMARY KEY,
    code_hash CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL UNIQUE,
    user_id BIGINT UNSIGNED NULL,
    expires_at DATETIME(6) NOT NULL COMMENT 'UTC',
    completed_at DATETIME(6) NULL COMMENT 'UTC，已关联新小程序',
    CONSTRAINT fk_mobile_web_invitation_person FOREIGN KEY (person_id) REFERENCES person_profile(id),
    CONSTRAINT fk_mobile_web_invitation_user FOREIGN KEY (user_id) REFERENCES user_profile(id),
    CONSTRAINT ck_mobile_web_invitation_stages CHECK (completed_at IS NULL OR user_id IS NOT NULL)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;
