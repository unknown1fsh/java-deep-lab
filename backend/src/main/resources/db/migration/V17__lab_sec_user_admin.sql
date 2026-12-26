CREATE TABLE lab_sec_role (
    code VARCHAR(20) PRIMARY KEY,
    rank INT NOT NULL
);

INSERT INTO lab_sec_role (code, rank) VALUES ('ADMIN', 30), ('MANAGER', 20), ('VIEWER', 10);

CREATE TABLE lab_sec_user (
    id UUID PRIMARY KEY,
    run_id UUID NOT NULL,
    username VARCHAR(40) NOT NULL,
    UNIQUE (run_id, username)
);

CREATE INDEX lab_sec_user_run_idx ON lab_sec_user (run_id);

CREATE TABLE lab_sec_user_role (
    user_id UUID REFERENCES lab_sec_user(id) ON DELETE CASCADE,
    role_code VARCHAR(20) REFERENCES lab_sec_role(code),
    PRIMARY KEY (user_id, role_code)
);

CREATE TABLE lab_sec_audit (
    id BIGSERIAL PRIMARY KEY,
    run_id UUID NOT NULL,
    actor VARCHAR(40) NOT NULL,
    action VARCHAR(10) NOT NULL,
    target VARCHAR(40) NOT NULL,
    role_code VARCHAR(20) NOT NULL,
    decision VARCHAR(10) NOT NULL,
    reason VARCHAR(40) NOT NULL
);

CREATE INDEX lab_sec_audit_run_idx ON lab_sec_audit (run_id);
