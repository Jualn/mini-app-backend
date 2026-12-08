ALTER TABLE learning_task_assignment
    ADD COLUMN first_submission_window JSON NULL,
    ADD COLUMN late_supplement_opened BOOLEAN NOT NULL DEFAULT FALSE;
