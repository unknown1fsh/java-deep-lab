-- SPEC-01 Dynamic Query Builder lab: 60 seeded lab products with deterministic category, price, stock and name.
-- No index other than the primary key, so the EXPLAIN experiment shows a Seq Scan on lab_spec_product.
CREATE TABLE lab_spec_product (
    id            BIGINT        PRIMARY KEY,
    name          VARCHAR(100)  NOT NULL,
    category      VARCHAR(20)   NOT NULL,
    price         NUMERIC(10,2) NOT NULL,
    stock         INT           NOT NULL,
    internal_cost NUMERIC(10,2) NOT NULL
);

INSERT INTO lab_spec_product (id, name, category, price, stock, internal_cost)
SELECT g,
       CASE WHEN g % 7 = 0 THEN 'Java Product ' || LPAD(g::text, 2, '0')
            ELSE 'Product ' || LPAD(g::text, 2, '0') END,
       CASE WHEN g % 3 = 0 THEN 'BOOKS' WHEN g % 3 = 1 THEN 'GAMES' ELSE 'TOOLS' END,
       ROUND((10 + (g * 7) % 50 + ((g % 3) * 0.5))::numeric, 2),
       (g * 11) % 30,
       ROUND(((10 + (g * 7) % 50 + ((g % 3) * 0.5)) * 0.60)::numeric, 2)
FROM generate_series(1, 60) AS g;
