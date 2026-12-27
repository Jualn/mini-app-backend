-- Batch lateness evidence is independent of each person's attendance decision.
-- Existing operator/time fields retain attribution; historical rows remain NULL, never inferred.
ALTER TABLE service_participant
    ADD COLUMN overdue_reason VARCHAR(2000) NULL COMMENT 'Reason for overdue absence recognition';

ALTER TABLE service_record_revision
    ADD COLUMN overdue_reason VARCHAR(2000) NULL COMMENT 'Reason for overdue initial attendance recognition';
