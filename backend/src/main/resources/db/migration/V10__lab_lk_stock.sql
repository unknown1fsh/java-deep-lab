-- LK-01 optimistic locking lab: each experiment seeds one row for its own UUID run id and deletes it again.
CREATE TABLE lab_lk_stock (
    id      BIGSERIAL    PRIMARY KEY,
    run_id  UUID         NOT NULL,
    product VARCHAR(40)  NOT NULL,
    stock   INT          NOT NULL,
    version BIGINT       NOT NULL DEFAULT 0
);

CREATE INDEX idx_lab_lk_stock_run_id ON lab_lk_stock (run_id);
