-- JPA-02 N+1 query lab: 100 orders with exactly 2 lines each (200 lines). Read-only lab data with plain ids.
CREATE TABLE lab_n1_order (
    id       BIGINT      PRIMARY KEY,
    customer VARCHAR(60) NOT NULL
);

CREATE TABLE lab_n1_order_line (
    id       BIGINT      PRIMARY KEY,
    order_id BIGINT      NOT NULL REFERENCES lab_n1_order (id),
    product  VARCHAR(60) NOT NULL,
    quantity INT         NOT NULL
);

CREATE INDEX idx_lab_n1_order_line_order_id ON lab_n1_order_line (order_id);

INSERT INTO lab_n1_order (id, customer)
SELECT g, 'Customer ' || g
FROM generate_series(1, 100) AS g;

INSERT INTO lab_n1_order_line (id, order_id, product, quantity)
SELECT (o * 2) + l - 1, o, 'Product ' || o || '-' || l, l
FROM generate_series(1, 100) AS o
CROSS JOIN generate_series(1, 2) AS l;
