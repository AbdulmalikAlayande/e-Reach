-- The password-plus-MFA way past a backoff has its own limit (D-036), so it needs its own window start:
-- first_failed_at belongs to password failures and is cleared when their window resets.
ALTER TABLE sign_in_throttle ADD COLUMN mfa_first_failed_at TIMESTAMPTZ;
