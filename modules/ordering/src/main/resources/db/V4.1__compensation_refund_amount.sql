ALTER TABLE ordering_compensation_tasks
    ADD COLUMN IF NOT EXISTS amount NUMERIC(19, 2),
    ADD COLUMN IF NOT EXISTS currency VARCHAR(3);
