-- Manual migration. Pending accounts remain pending; old verification links are invalidated.
ALTER TABLE accounts
    ADD COLUMN verification_otp_hash VARCHAR(255) NULL,
    ADD COLUMN verification_otp_expires_at DATETIME(6) NULL,
    ADD COLUMN verification_attempts INT NOT NULL DEFAULT 0,
    ADD COLUMN verification_send_window_started_at DATETIME(6) NULL,
    ADD COLUMN verification_send_count INT NOT NULL DEFAULT 0;

UPDATE accounts
SET verification_token_hash = NULL,
    verification_expires_at = NULL
WHERE verification_token_hash IS NOT NULL
   OR verification_expires_at IS NOT NULL;

ALTER TABLE accounts
    ADD CONSTRAINT chk_account_verification_attempts
        CHECK (verification_attempts BETWEEN 0 AND 5),
    ADD CONSTRAINT chk_account_verification_send_count
        CHECK (verification_send_count >= 0);
