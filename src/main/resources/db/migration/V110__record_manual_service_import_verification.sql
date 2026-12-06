ALTER TABLE service_import_row
    ADD COLUMN verification_reference VARCHAR(2000) NULL COMMENT 'Administrator reference to the original service evidence',
    ADD COLUMN verified_by BIGINT UNSIGNED NULL COMMENT 'User who checked the original service evidence',
    ADD COLUMN verified_at DATETIME(6) NULL COMMENT 'UTC time of the manual verification',
    ADD CONSTRAINT ck_service_import_row_verification CHECK (
        (verification_reference IS NULL AND verified_by IS NULL AND verified_at IS NULL)
        OR (manually_matched = TRUE AND verification_reference IS NOT NULL AND verified_by IS NOT NULL AND verified_at IS NOT NULL)
    );
