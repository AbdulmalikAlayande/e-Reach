-- Who did what, and when (PRD F4, ADR-009, D-055). The application may only add rows; sealing them comes later.

-- The actor of a sign-in attempt, before it is known who is there.
INSERT INTO user_account (id, kind, username, full_name, must_change_password, created_by, updated_by)
VALUES ('00000000-0000-7000-8000-000000000005', 'system', 'system.sign_in', 'Sign-in', false,
        '00000000-0000-7000-8000-000000000001', '00000000-0000-7000-8000-000000000001');

-- Every set of policies this server has run, as a record only: the running code reads them from the release (ADR-008).
CREATE TABLE policy_set (
    version     TEXT PRIMARY KEY CHECK (version ~ '^[0-9a-f]{64}$'),   -- SHA-256 of the policy files
    definition  JSONB NOT NULL,                                        -- the files, by name
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_by  UUID NOT NULL DEFAULT '00000000-0000-7000-8000-000000000001'   -- the server itself, at startup
);
REVOKE UPDATE ON policy_set FROM ereach_app;

CREATE TABLE audit_event (
    id              UUID PRIMARY KEY,
    facility_id     UUID REFERENCES facility (id)               -- empty outside a facility, such as at sign-in
        DEFAULT NULLIF(current_setting('app.facility_id', true), '')::UUID,
    seq             BIGINT GENERATED ALWAYS AS IDENTITY,
    occurred_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    actor_user_id   UUID NOT NULL DEFAULT NULLIF(current_setting('app.user_id', true), '')::UUID,
    actor_roles     TEXT[] NOT NULL DEFAULT '{}',
    sign_in_id      UUID,                                       -- joins the events of one sign-in; never the session ID
    action          TEXT NOT NULL CHECK (btrim(action) <> ''),
    resource_type   TEXT NOT NULL CHECK (btrim(resource_type) <> ''),
    resource_id     UUID,
    decision        TEXT NOT NULL CHECK (decision IN ('allow', 'deny')),
    policy_ids      TEXT[] NOT NULL DEFAULT '{}',
    policy_version  TEXT REFERENCES policy_set (version),       -- empty when no policy was asked
    client_ip       INET,
    details         JSONB NOT NULL DEFAULT '{}'::JSONB,         -- only the keys of AuditDetail; never patient data

    CONSTRAINT ux_audit_event_seq UNIQUE (seq),
    CONSTRAINT ux_audit_event_facility_id UNIQUE (facility_id, id),
    CONSTRAINT ck_audit_event_policy CHECK (cardinality(policy_ids) = 0 OR policy_version IS NOT NULL)
);
CREATE INDEX ix_audit_event_actor ON audit_event (facility_id, actor_user_id, occurred_at);
REVOKE UPDATE ON audit_event FROM ereach_app;

-- A facility sees its own events. Nobody can add one for another facility or in another person's name.
ALTER TABLE audit_event ENABLE ROW LEVEL SECURITY;
ALTER TABLE audit_event FORCE ROW LEVEL SECURITY;
CREATE POLICY p_audit_event ON audit_event
    USING (facility_id IS NOT DISTINCT FROM NULLIF(current_setting('app.facility_id', true), '')::UUID)
    WITH CHECK (facility_id IS NOT DISTINCT FROM NULLIF(current_setting('app.facility_id', true), '')::UUID
        AND actor_user_id = NULLIF(current_setting('app.user_id', true), '')::UUID);
