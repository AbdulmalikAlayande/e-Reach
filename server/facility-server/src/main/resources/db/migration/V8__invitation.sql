-- One row per invitation to join a facility (D-010, D-050). The licence details of a clinician are added with the
-- invitations that facility admins send.
CREATE TABLE invitation (
    id            UUID PRIMARY KEY,
    facility_id   UUID NOT NULL REFERENCES facility (id),
    code_hash     BYTEA NOT NULL CHECK (length(code_hash) = 32),   -- SHA-256 of the 16 characters, never the code
    full_name     TEXT NOT NULL CHECK (btrim(full_name) <> ''),
    email         TEXT NOT NULL CHECK (email = lower(email) AND email ~ '^[^@\s]+@[^@\s]+\.[^@\s]+$'),
    phone         TEXT CHECK (phone ~ '^\+[1-9][0-9]{6,14}$'),
    department    TEXT CHECK (btrim(department) <> ''),
    role_codes    TEXT[] NOT NULL CHECK (cardinality(role_codes) > 0 AND role_codes <@ ARRAY[
        'records_officer', 'nurse', 'doctor', 'lab_scientist', 'pharmacist', 'cashier',
        'accounts_officer', 'insurance_officer', 'facility_admin', 'medical_director',
        'data_protection_lead']::TEXT[]),
    valid_from    DATE NOT NULL,                                   -- become the dates of the membership
    valid_to      DATE CHECK (valid_to >= valid_from),
    expires_at    TIMESTAMPTZ NOT NULL,
    accepted_at   TIMESTAMPTZ,
    accepted_by   UUID REFERENCES user_account (id),
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_by    UUID NOT NULL DEFAULT NULLIF(current_setting('app.user_id', true), '')::UUID,
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by    UUID NOT NULL DEFAULT NULLIF(current_setting('app.user_id', true), '')::UUID,
    row_version   BIGINT NOT NULL DEFAULT 0,
    deleted_at    TIMESTAMPTZ,                                     -- set when cancelled or replaced

    CONSTRAINT ux_invitation_code UNIQUE (code_hash),
    CONSTRAINT ck_invitation_accepted CHECK ((accepted_at IS NULL) = (accepted_by IS NULL))
);

-- One unused invitation per person and facility.
CREATE UNIQUE INDEX ux_invitation_unused ON invitation (facility_id, email)
    WHERE accepted_at IS NULL AND deleted_at IS NULL;
CREATE TRIGGER tg_invitation_audit_columns BEFORE UPDATE ON invitation
    FOR EACH ROW EXECUTE FUNCTION set_audit_columns();

-- Visible inside its facility. Someone accepting is not signed in and knows no facility yet, so whoever holds the code
-- may also read that one row, through the hash the server sets for the transaction.
ALTER TABLE invitation ENABLE ROW LEVEL SECURITY;
ALTER TABLE invitation FORCE ROW LEVEL SECURITY;
CREATE POLICY p_invitation ON invitation
    USING (facility_id = NULLIF(current_setting('app.facility_id', true), '')::UUID
        OR encode(code_hash, 'hex') = NULLIF(current_setting('app.invitation_code_hash', true), ''))
    WITH CHECK (facility_id = NULLIF(current_setting('app.facility_id', true), '')::UUID);
