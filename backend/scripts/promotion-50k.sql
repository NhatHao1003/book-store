-- ECO50K: discount up to 50,000 VND on book subtotal >= 10,000 VND; 100 uses; valid for 30 days.
-- Run from the repository root in MariaDB: SOURCE backend/scripts/promotion-50k.sql;
-- Re-running preserves an existing code, its validity period and usage count.
USE ecobook_db;
SET NAMES utf8mb4;

INSERT INTO promotions (
    code, name, discount_type, discount_value, max_discount_amount,
    min_order_value, usage_limit, used_count, start_at, end_at, active
) VALUES (
    'ECO50K', 'Giam 50.000 dong', 'FIXED', 50000, NULL,
    10000, 100, 0, UTC_TIMESTAMP(6), DATE_ADD(UTC_TIMESTAMP(6), INTERVAL 30 DAY), TRUE
)
ON DUPLICATE KEY UPDATE code = code;

SELECT code, discount_type, discount_value, min_order_value,
       usage_limit, used_count, start_at, end_at, active
FROM promotions
WHERE code = 'ECO50K';
