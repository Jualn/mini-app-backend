ALTER TABLE points_learning_entry
 ADD COLUMN project VARCHAR(55) NOT NULL DEFAULT 'LEARNING_TASK' COMMENT 'Fixed source project for this revision',
 ADD COLUMN credited_on DATE NULL COMMENT 'Explicit business date within the declared period',
 ADD CONSTRAINT ck_learning_credit_day CHECK (credited_on IS NULL OR credited_on BETWEEN scope_from AND scope_through);
