-- A zero-check round is a manual intake, anchored by a WEB_MANUAL_INTAKE log.
-- It has no automated checks or callbacks and must be decided by an authorized reviewer.
ALTER TABLE content_safety_review
    ADD COLUMN manual_intake BOOLEAN NOT NULL DEFAULT FALSE,
    DROP CHECK ck_safety_checks,
    ADD CONSTRAINT ck_safety_check_mode CHECK (
        (manual_intake = FALSE AND expected_checks > 0) OR (manual_intake = TRUE AND expected_checks = 0)
    );
