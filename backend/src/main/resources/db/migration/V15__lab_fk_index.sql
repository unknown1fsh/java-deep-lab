-- NEW-04 foreign key index lab: 1000 parents and 50000 children; only parents 1..500 have children and parent_id has no index.
CREATE TABLE lab_fk_parent (
    id   BIGINT      PRIMARY KEY,
    name VARCHAR(40) NOT NULL
);
INSERT INTO lab_fk_parent (id, name)
SELECT i, 'parent-' || i
FROM generate_series(1, 1000) AS i;

CREATE TABLE lab_fk_child (
    id        BIGINT      PRIMARY KEY,
    parent_id BIGINT      NOT NULL,
    payload   VARCHAR(40) NOT NULL,
    CONSTRAINT lab_fk_child_parent_fk FOREIGN KEY (parent_id) REFERENCES lab_fk_parent (id)
);
INSERT INTO lab_fk_child (id, parent_id, payload)
SELECT i, ((i - 1) % 500) + 1, 'payload-' || i
FROM generate_series(1, 50000) AS i;

ANALYZE lab_fk_parent;
ANALYZE lab_fk_child;
