-- Wrong PINs since the last right PIN or full sign-in (PRD F2, D-053). At three, only a full sign-in helps. It is
-- kept on the account and not in the session, so guesses sent together, or from two sessions, share one count.
ALTER TABLE user_account
    ADD COLUMN pin_failures INTEGER NOT NULL DEFAULT 0 CHECK (pin_failures BETWEEN 0 AND 3);
