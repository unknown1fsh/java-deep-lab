-- JPA-01 entity lifecycle lab: a minimal note table whose entity is mapped by LabNote.
CREATE TABLE lab_jpa_note (
    id      BIGSERIAL PRIMARY KEY,
    title   VARCHAR(100) NOT NULL,
    version BIGINT       NOT NULL DEFAULT 0
);
