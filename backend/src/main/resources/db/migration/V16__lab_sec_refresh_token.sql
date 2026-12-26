CREATE TABLE lab_sec_refresh_token (
    id UUID PRIMARY KEY,
    family_id UUID NOT NULL,
    parent_id UUID,
    token_hash CHAR(64) NOT NULL UNIQUE,
    status VARCHAR(10) NOT NULL CHECK (status IN ('ACTIVE', 'ROTATED', 'REVOKED')),
    issued_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX lab_sec_refresh_token_family_idx ON lab_sec_refresh_token (family_id);
