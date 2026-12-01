-- Read-only preflight. Results contain account IDs only; do not export account PII.
-- Resolve every returned ID before applying V12. Do not repair or delete rows automatically.

SELECT id AS invalid_account_id
FROM accounts
WHERE full_name IS NULL OR CHAR_LENGTH(TRIM(full_name)) NOT BETWEEN 1 AND 150
   OR email IS NULL OR CHAR_LENGTH(TRIM(email)) NOT BETWEEN 1 AND 255
   OR email REGEXP '[[:space:]]'
   OR email NOT REGEXP '^[^[:space:]@]+@[^[:space:]@]+[.][^[:space:]@]+$'
   OR phone IS NULL OR phone NOT REGEXP '^0[0-9]{9}$'
   OR password_hash IS NULL OR CHAR_LENGTH(password_hash) NOT BETWEEN 1 AND 255
   OR role IS NULL OR role NOT IN ('CUSTOMER', 'ADMIN')
   OR status IS NULL OR status NOT IN ('ACTIVE', 'BLOCKED', 'PENDING_VERIFICATION')
   OR token_version < 0
ORDER BY id;

SELECT a.id AS first_account_id, b.id AS second_account_id
FROM accounts a
JOIN accounts b
  ON a.id < b.id
 AND LOWER(TRIM(a.email)) = LOWER(TRIM(b.email))
ORDER BY a.id, b.id;

-- Reports IDs whose email is not stored in the normalized form used by registration.
SELECT id AS unnormalized_email_account_id
FROM accounts
WHERE email <> LOWER(TRIM(email))
ORDER BY id;

SELECT tc.CONSTRAINT_NAME, cc.CHECK_CLAUSE
FROM information_schema.TABLE_CONSTRAINTS tc
JOIN information_schema.CHECK_CONSTRAINTS cc
  ON cc.CONSTRAINT_SCHEMA = tc.CONSTRAINT_SCHEMA
 AND cc.CONSTRAINT_NAME = tc.CONSTRAINT_NAME
WHERE tc.TABLE_SCHEMA = DATABASE()
  AND tc.TABLE_NAME = 'accounts'
  AND tc.CONSTRAINT_TYPE = 'CHECK'
ORDER BY tc.CONSTRAINT_NAME;
