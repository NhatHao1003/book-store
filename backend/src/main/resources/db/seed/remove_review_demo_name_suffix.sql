-- Remove the display-name suffix from the three existing locked review accounts.
-- Safe to rerun; preserve account IDs, credentials, reviews and order history.
SET NAMES utf8mb4;
START TRANSACTION;
UPDATE accounts
SET full_name=LEFT(full_name,CHAR_LENGTH(full_name)-CHAR_LENGTH(' (dữ liệu mẫu)'))
WHERE password_hash='!disabled-review-demo' AND status='BLOCKED'
  AND (
    (email='review-demo.a@sample.invalid' AND full_name='Minh Anh (dữ liệu mẫu)')
    OR (email='review-demo.b@sample.invalid' AND full_name='Quang Huy (dữ liệu mẫu)')
    OR (email='review-demo.c@sample.invalid' AND full_name='Thu Hà (dữ liệu mẫu)')
  );
SELECT ROW_COUNT() AS updated_account_names;
COMMIT;
SELECT id,full_name FROM accounts
WHERE email IN ('review-demo.a@sample.invalid','review-demo.b@sample.invalid','review-demo.c@sample.invalid')
  AND password_hash='!disabled-review-demo' AND status='BLOCKED'
ORDER BY id;
