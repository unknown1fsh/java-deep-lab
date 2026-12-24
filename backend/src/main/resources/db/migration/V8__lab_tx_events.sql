-- TX-01 Transaction propagation lab: each experiment writes rows for its own UUID run id and deletes them again.
CREATE TABLE lab_tx_event (
    id     BIGSERIAL   PRIMARY KEY,
    run_id UUID        NOT NULL,
    label  VARCHAR(40) NOT NULL
);

CREATE INDEX idx_lab_tx_event_run_id ON lab_tx_event (run_id);
