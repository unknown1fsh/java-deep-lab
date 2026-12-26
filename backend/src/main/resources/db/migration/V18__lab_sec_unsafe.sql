-- SEC-06: fake rows for the OWASP unsafe lab. The lab only reads them, in read-only transactions.
CREATE TABLE lab_sec_unsafe_customer (
    id BIGINT PRIMARY KEY,
    username VARCHAR(40) NOT NULL UNIQUE,
    secret_note VARCHAR(80) NOT NULL
);

INSERT INTO lab_sec_unsafe_customer (id, username, secret_note) VALUES
    (1, 'alice', 'demo note A'),
    (2, 'bob', 'demo note B'),
    (3, 'carol', 'demo note C');

CREATE TABLE lab_sec_unsafe_order (
    id BIGINT PRIMARY KEY,
    owner VARCHAR(40) NOT NULL REFERENCES lab_sec_unsafe_customer (username),
    item VARCHAR(60) NOT NULL,
    total NUMERIC(10, 2) NOT NULL
);

INSERT INTO lab_sec_unsafe_order (id, owner, item, total) VALUES
    (101, 'alice', 'demo keyboard', 49.90),
    (102, 'bob', 'demo monitor', 189.00),
    (103, 'carol', 'demo lamp', 24.50);
