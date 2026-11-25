-- Optional one-time cleanup for demo reviews created by the earlier seed.
-- Only remove the exact leading prefix on the three locked demo accounts.
SET NAMES utf8mb4;
START TRANSACTION;
UPDATE book_reviews r JOIN accounts a ON a.id=r.account_id
SET r.comment=SUBSTRING(r.comment,CHAR_LENGTH('[Dữ liệu mẫu] ')+1),
    r.version=r.version+1,r.updated_at=UTC_TIMESTAMP(6)
WHERE a.email IN ('review-demo.a@sample.invalid','review-demo.b@sample.invalid','review-demo.c@sample.invalid')
  AND a.password_hash='!disabled-review-demo'
  AND LEFT(r.comment,CHAR_LENGTH('[Dữ liệu mẫu] '))='[Dữ liệu mẫu] ';
SELECT ROW_COUNT() AS updated_reviews;
COMMIT;
SELECT COUNT(*) AS remaining_prefixed_demo_reviews
FROM book_reviews r JOIN accounts a ON a.id=r.account_id
WHERE a.email IN ('review-demo.a@sample.invalid','review-demo.b@sample.invalid','review-demo.c@sample.invalid')
  AND a.password_hash='!disabled-review-demo'
  AND LEFT(r.comment,CHAR_LENGTH('[Dữ liệu mẫu] '))='[Dữ liệu mẫu] ';
