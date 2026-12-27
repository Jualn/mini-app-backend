-- A discarded draft never owns a service item; preserve its definition and audit history.
ALTER TABLE duty_plan DROP CHECK ck_duty_plan_status,
    ADD CONSTRAINT ck_duty_plan_status CHECK ((status IN ('DRAFT','DISCARDED') AND item_id IS NULL)
        OR (status IN ('ACTIVE','PAUSED','ENDED') AND item_id IS NOT NULL));
