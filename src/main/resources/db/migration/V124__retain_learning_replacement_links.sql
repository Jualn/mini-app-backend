ALTER TABLE learning_task
    ADD COLUMN replaces_task_id BIGINT NULL,
    ADD COLUMN carried_assignment_ids JSON NULL;

ALTER TABLE learning_task_assignment
    ADD COLUMN carried_forward_from_assignment_id BIGINT NULL;
