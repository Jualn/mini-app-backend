CREATE TABLE notification_controls (
    user_id BIGINT UNSIGNED NOT NULL PRIMARY KEY,
    notifications_enabled TINYINT(1) NOT NULL DEFAULT 1,
    wechat_mini_program_enabled TINYINT(1) NOT NULL DEFAULT 1,
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    CONSTRAINT chk_notification_controls CHECK (notifications_enabled IN (0,1) AND wechat_mini_program_enabled IN (0,1))
) ENGINE=InnoDB;
