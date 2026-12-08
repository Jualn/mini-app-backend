ALTER TABLE learning_task_assignment
    ADD COLUMN personal_first_deadline DATETIME(6) NULL COMMENT 'Business time; overrides the task first deadline';

ALTER TABLE learning_task_preview
    ADD COLUMN new_assignment_deadline DATETIME(6) NULL COMMENT 'Business time for new or restored assignments only',
    ADD COLUMN restore_unstarted_revoked BOOLEAN NOT NULL DEFAULT FALSE;
