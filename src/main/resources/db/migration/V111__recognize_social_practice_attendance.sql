-- A confirmed social-practice occurrence may have no trustworthy duration.
ALTER TABLE service_item DROP CHECK ck_service_item_category,
    ADD CONSTRAINT ck_service_item_category CHECK (
        category IN ('VOLUNTEERING', 'DUTY_SERVICE', 'SOCIAL_PRACTICE')
        AND (activity_id IS NULL OR category IN ('VOLUNTEERING', 'SOCIAL_PRACTICE')));

ALTER TABLE service_record DROP CHECK ck_service_record_minutes,
    ADD CONSTRAINT ck_service_record_minutes CHECK (
        (state = 'EFFECTIVE' AND (minutes IS NULL OR minutes > 0))
        OR (state = 'REVOKED' AND minutes IS NULL));
