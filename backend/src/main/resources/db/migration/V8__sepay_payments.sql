-- Upgrade an existing database once; never rerun the resetting bootstrap for this migration.
ALTER TABLE orders ADD COLUMN paid_at DATETIME(6) NULL;

CREATE TABLE payment_receipts (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    provider_transaction_id BIGINT NOT NULL,
    order_id BIGINT NULL,
    payment_code VARCHAR(255) NULL,
    account_number VARCHAR(100) NOT NULL,
    gateway VARCHAR(100) NOT NULL,
    transfer_type VARCHAR(8) NOT NULL,
    amount DECIMAL(15,2) NOT NULL,
    reference_code VARCHAR(255) NULL,
    received_at DATETIME(6) NOT NULL,
    processing_status VARCHAR(32) NOT NULL,
    reason VARCHAR(255) NULL,
    CONSTRAINT uk_payment_provider_transaction UNIQUE (provider_transaction_id),
    CONSTRAINT fk_payment_order FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE RESTRICT,
    KEY idx_payment_order (order_id),
    KEY idx_payment_review (processing_status, received_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
