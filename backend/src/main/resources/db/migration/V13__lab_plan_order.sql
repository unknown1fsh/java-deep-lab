-- SQL-01 execution plan lab: 20 000 deterministic rows that the lab only reads. Indexes are created inside a rolled-back transaction per request.
CREATE TABLE lab_plan_order (
    id          BIGINT       PRIMARY KEY,
    order_no    VARCHAR(20)  NOT NULL,
    customer_id INT          NOT NULL,
    status      VARCHAR(10)  NOT NULL,
    email       VARCHAR(60)  NOT NULL,
    amount      INT          NOT NULL
);
INSERT INTO lab_plan_order (id, order_no, customer_id, status, email, amount)
SELECT i,
       'ORD-' || lpad(i::text, 6, '0'),
       i % 2000,
       CASE WHEN i % 20 = 0 THEN 'PAID' ELSE 'NEW' END,
       'User' || i || '@Example.test',
       (i * 37) % 1000
FROM generate_series(1, 20000) AS i;
ANALYZE lab_plan_order;
