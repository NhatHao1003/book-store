-- Run once on the selected database BEFORE starting the updated backend.
CREATE TABLE IF NOT EXISTS activity_events (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    event_id VARCHAR(100) NOT NULL,
    event_type VARCHAR(40) NOT NULL,
    visitor_id CHAR(36) NOT NULL,
    account_id BIGINT NULL,
    book_id BIGINT NULL,
    order_id BIGINT NULL,
    search_query VARCHAR(500) NULL,
    search_mode VARCHAR(10) NULL,
    source VARCHAR(20) NULL,
    created_at DATETIME(6) NOT NULL,
    CONSTRAINT uk_activity_event_id UNIQUE (event_id),
    INDEX idx_activity_created_at (created_at),
    INDEX idx_activity_type_date (event_type, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
