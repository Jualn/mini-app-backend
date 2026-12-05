ALTER TABLE activity
    ADD COLUMN registration_audience JSON NULL COMMENT 'Restricted platform registration audience; NULL means OPEN',
    ADD COLUMN registration_policy_version BIGINT NOT NULL DEFAULT 1 COMMENT 'Strong registration policy version';
