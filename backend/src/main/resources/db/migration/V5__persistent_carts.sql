-- Additive migration: run before starting the persistent-cart backend.
CREATE TABLE IF NOT EXISTS carts (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 account_id BIGINT NOT NULL UNIQUE,
 promotion_code VARCHAR(50) NULL,
 created_at DATETIME(6) NOT NULL,
 updated_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_carts_account FOREIGN KEY(account_id) REFERENCES accounts(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE IF NOT EXISTS cart_items (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 cart_id BIGINT NOT NULL,
 book_id BIGINT NOT NULL,
 quantity INT NOT NULL,
 CONSTRAINT uk_cart_book UNIQUE(cart_id,book_id),
 CONSTRAINT chk_cart_quantity CHECK(quantity BETWEEN 1 AND 999),
 CONSTRAINT fk_cart_items_cart FOREIGN KEY(cart_id) REFERENCES carts(id) ON DELETE CASCADE,
 CONSTRAINT fk_cart_items_book FOREIGN KEY(book_id) REFERENCES books(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
CREATE TABLE IF NOT EXISTS cart_merge_receipts (
 merge_key VARCHAR(36) NOT NULL PRIMARY KEY,
 account_id BIGINT NOT NULL,
 request_hash VARCHAR(64) NOT NULL,
 result LONGTEXT NOT NULL,
 created_at DATETIME(6) NOT NULL,
 CONSTRAINT fk_cart_merge_account FOREIGN KEY(account_id) REFERENCES accounts(id),
 CONSTRAINT chk_cart_merge_result CHECK(JSON_VALID(result))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
