-- NEW-03 ddl-auto lab: a read-only table whose schema Hibernate update would like to change. The lab never commits DDL.
CREATE TABLE lab_ddl_customer (
    id   BIGINT       PRIMARY KEY,
    name VARCHAR(40)  NOT NULL
);
INSERT INTO lab_ddl_customer (id, name) VALUES (1, 'Ada'), (2, 'Linus');
