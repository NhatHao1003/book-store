-- MariaDB: run once BEFORE starting the updated application. No database reset.
-- books.review_count already exists in database.sql; older deployments may lack it.
ALTER TABLE books ADD COLUMN IF NOT EXISTS review_count INT NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS book_reviews (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    book_id INT NOT NULL,
    account_id BIGINT NOT NULL,
    rating INT NOT NULL,
    comment VARCHAR(2000) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'VISIBLE',
    moderation_reason VARCHAR(500) NULL,
    moderated_by BIGINT NULL,
    moderated_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_book_review_owner UNIQUE (book_id, account_id),
    CONSTRAINT chk_book_review_rating CHECK (rating BETWEEN 1 AND 5),
    CONSTRAINT chk_book_review_status CHECK (status IN ('VISIBLE', 'HIDDEN')),
    CONSTRAINT fk_book_reviews_book FOREIGN KEY (book_id) REFERENCES books(id),
    CONSTRAINT fk_book_reviews_account FOREIGN KEY (account_id) REFERENCES accounts(id),
    INDEX idx_book_reviews_listing (book_id, status, created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- database.sql contains a legacy reviews table. Preserve it, copy valid rows once.
-- This also works on deployments that never created that legacy table.
SET @has_legacy_reviews = (SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE() AND table_name='reviews');
SET @copy_legacy_reviews = IF(@has_legacy_reviews > 0,
 'INSERT INTO book_reviews(book_id,account_id,rating,comment,status,created_at,updated_at,version) SELECT r.book_id,r.account_id,r.rating,COALESCE(NULLIF(TRIM(r.comment),''''),''(Đánh giá cũ không kèm bình luận)''),''VISIBLE'',r.created_at,r.created_at,0 FROM reviews r JOIN books b ON b.id=r.book_id JOIN accounts a ON a.id=r.account_id WHERE r.rating BETWEEN 1 AND 5 AND NOT EXISTS (SELECT 1 FROM book_reviews n WHERE n.book_id=r.book_id AND n.account_id=r.account_id)',
 'SELECT 1');
PREPARE copy_reviews FROM @copy_legacy_reviews;
EXECUTE copy_reviews;
DEALLOCATE PREPARE copy_reviews;

UPDATE books b LEFT JOIN (
    SELECT book_id, ROUND(AVG(rating),2) AS average_rating, COUNT(*) AS total
    FROM book_reviews WHERE status='VISIBLE' GROUP BY book_id
) r ON r.book_id=b.id
SET b.rating_average=COALESCE(r.average_rating,0), b.review_count=COALESCE(r.total,0), b.version=b.version+1;
