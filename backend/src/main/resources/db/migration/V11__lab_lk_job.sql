-- LK-02 pessimistic locking lab: each experiment seeds five jobs for its own UUID run id and deletes them again.
CREATE TABLE lab_lk_job (
    id     BIGSERIAL    PRIMARY KEY,
    run_id UUID         NOT NULL,
    name   VARCHAR(40)  NOT NULL,
    status VARCHAR(20)  NOT NULL DEFAULT 'NEW'
);

CREATE INDEX idx_lab_lk_job_run_id ON lab_lk_job (run_id);
