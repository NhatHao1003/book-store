-- Manual migration. Run the preflight SQL and resolve reported account IDs first.
-- MariaDB DDL implicitly commits; retain a backup and run each ALTER in order.
ALTER TABLE accounts
    ADD COLUMN verification_token_hash VARCHAR(64) NULL,
    ADD COLUMN verification_expires_at DATETIME(6) NULL,
    ADD COLUMN verification_last_sent_at DATETIME(6) NULL;

ALTER TABLE accounts
    ADD UNIQUE INDEX uk_accounts_verification_token_hash (verification_token_hash);

ALTER TABLE accounts
    DROP CONSTRAINT chk_account_status,
    ADD CONSTRAINT chk_account_status
        CHECK (status IN ('PENDING_VERIFICATION', 'ACTIVE', 'BLOCKED'));

-- Add the non-negative guard only when no equivalent token_version CHECK exists.
SET @has_account_token_version_check = (
    SELECT COUNT(*)
    FROM information_schema.CHECK_CONSTRAINTS cc
    JOIN information_schema.TABLE_CONSTRAINTS tc
      ON tc.CONSTRAINT_SCHEMA = cc.CONSTRAINT_SCHEMA
     AND tc.CONSTRAINT_NAME = cc.CONSTRAINT_NAME
     AND tc.TABLE_NAME = 'accounts'
    WHERE tc.TABLE_SCHEMA = DATABASE()
      AND tc.CONSTRAINT_TYPE = 'CHECK'
      AND REPLACE(REPLACE(LOWER(cc.CHECK_CLAUSE), '`', ''), ' ', '') REGEXP 'token_version>=0'
);
SET @account_token_version_check_ddl = IF(
    @has_account_token_version_check = 0,
    'ALTER TABLE accounts ADD CONSTRAINT chk_account_token_version CHECK (token_version >= 0)',
    'SELECT ''token_version CHECK already exists'' AS migration_note'
);
PREPARE account_token_version_check_stmt FROM @account_token_version_check_ddl;
EXECUTE account_token_version_check_stmt;
DEALLOCATE PREPARE account_token_version_check_stmt;
