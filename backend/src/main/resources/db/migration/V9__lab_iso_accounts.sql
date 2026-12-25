-- TX-02 Transaction isolation lab: each experiment seeds rows for its own UUID run id and deletes them again.
CREATE TABLE lab_iso_account (
    id      BIGSERIAL    PRIMARY KEY,
    run_id  UUID         NOT NULL,
    owner   VARCHAR(20)  NOT NULL,
    balance INT          NOT NULL,
    on_call BOOLEAN      NOT NULL DEFAULT false
);

CREATE INDEX idx_lab_iso_account_run_id ON lab_iso_account (run_id);
