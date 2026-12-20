-- One row per write a client may retry (ADR-010, D-048). The row, the stored answer and the business change commit
-- together, so response_status is NULL only inside the transaction that inserts the row.
CREATE TABLE idempotency_record (
    id               UUID PRIMARY KEY,
    facility_id      UUID REFERENCES facility (id),      -- empty before a facility is chosen, such as creating one
    user_id          UUID NOT NULL REFERENCES user_account (id),
    idempotency_key  UUID NOT NULL,
    operation        TEXT NOT NULL,
    request_hash     BYTEA NOT NULL CHECK (length(request_hash) = 32),
    response_status  INTEGER,
    response_body    JSONB,
    expires_at       TIMESTAMPTZ NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),

    -- NULLS NOT DISTINCT, so a key is also used once when there is no facility.
    CONSTRAINT ux_idempotency_record_key UNIQUE NULLS NOT DISTINCT (facility_id, user_id, idempotency_key)
);
CREATE INDEX ix_idempotency_record_expiry ON idempotency_record (expires_at);

-- A stored answer is visible only to the user it was given to, in the same facility or in none.
ALTER TABLE idempotency_record ENABLE ROW LEVEL SECURITY;
ALTER TABLE idempotency_record FORCE ROW LEVEL SECURITY;
CREATE POLICY p_idempotency_record ON idempotency_record
    USING (facility_id IS NOT DISTINCT FROM NULLIF(current_setting('app.facility_id', true), '')::uuid
        AND user_id = NULLIF(current_setting('app.user_id', true), '')::uuid)
    WITH CHECK (facility_id IS NOT DISTINCT FROM NULLIF(current_setting('app.facility_id', true), '')::uuid
        AND user_id = NULLIF(current_setting('app.user_id', true), '')::uuid);

-- Expired rows are transport data and are really deleted.
GRANT DELETE ON idempotency_record TO ereach_app;
