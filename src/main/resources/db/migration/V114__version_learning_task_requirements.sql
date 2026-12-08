ALTER TABLE learning_task
    ADD COLUMN configuration_version BIGINT NOT NULL DEFAULT 1 COMMENT 'Submission requirements revision',
    ADD COLUMN allow_supplement BOOLEAN NOT NULL DEFAULT TRUE COMMENT 'Allow a rejected submission to be supplemented';
