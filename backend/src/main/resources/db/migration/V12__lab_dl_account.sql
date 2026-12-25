-- DB-01 deadlock lab: each experiment seeds two rows for its own UUID run id and deletes them again.
CREATE TABLE lab_dl_account (
    id      BIGSERIAL    PRIMARY KEY,
    run_id  UUID         NOT NULL,
    name    VARCHAR(40)  NOT NULL,
    balance INT          NOT NULL
);
CREATE INDEX idx_lab_dl_account_run_id ON lab_dl_account (run_id);
