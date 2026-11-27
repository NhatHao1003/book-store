-- READ ONLY: run on the intended schema before backup/V9 and again after V9.
-- Any duplicate, blank or boundary-whitespace category requires owner resolution.
-- Never merge, delete, rename, reset vouchers or rerun seed scripts automatically.
SELECT DATABASE() AS selected_database, VERSION() AS database_version,
       @@collation_database AS database_collation;

SELECT TABLE_NAME, TABLE_COLLATION FROM information_schema.TABLES
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME IN ('categories', 'books', 'promotions');

SELECT COLUMN_NAME, COLUMN_TYPE, IS_NULLABLE, COLLATION_NAME
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'categories';

SELECT INDEX_NAME, NON_UNIQUE, SEQ_IN_INDEX, COLUMN_NAME, SUB_PART
FROM information_schema.STATISTICS
WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'categories'
ORDER BY INDEX_NAME, SEQ_IN_INDEX;

-- Group under the actual column collation (including case/accent equivalence).
SELECT TRIM(name) AS normalized_name, COUNT(*) AS conflicting_count,
       GROUP_CONCAT(id ORDER BY id) AS category_ids
FROM categories GROUP BY TRIM(name) HAVING COUNT(*) > 1;

SELECT id, name, HEX(name) AS name_bytes FROM categories
WHERE name IS NULL OR TRIM(name) = '' OR OCTET_LENGTH(name) <> OCTET_LENGTH(TRIM(name))
   OR name REGEXP '^[[:space:][:cntrl:]]|[[:space:][:cntrl:]]$';

SELECT slug, COUNT(*) AS conflicting_count, GROUP_CONCAT(id ORDER BY id) AS category_ids
FROM categories GROUP BY slug HAVING COUNT(*) > 1;

SELECT CONSTRAINT_NAME, DELETE_RULE, UPDATE_RULE
FROM information_schema.REFERENTIAL_CONSTRAINTS
WHERE CONSTRAINT_SCHEMA = DATABASE() AND TABLE_NAME = 'books' AND REFERENCED_TABLE_NAME = 'categories';

-- Counts deliberately include ACTIVE and INACTIVE books.
SELECT c.id, c.name, COUNT(b.id) AS book_count FROM categories c
LEFT JOIN books b ON b.category_id = c.id GROUP BY c.id, c.name ORDER BY c.id;

-- Review legacy vouchers; these reports do not modify them or old order snapshots.
SELECT id, code, discount_type, discount_value, min_order_value, max_discount_amount,
       used_count, usage_limit, start_at, end_at, active
FROM promotions
WHERE discount_type <> 'PERCENT' OR max_discount_amount IS NULL OR max_discount_amount <= 0
   OR discount_value <= 0 OR (discount_type = 'PERCENT' AND discount_value > 100)
   OR min_order_value < 0 OR usage_limit IS NULL OR usage_limit < 1 OR used_count > usage_limit
   OR start_at >= end_at
ORDER BY id;

-- Confirm ECO50K values; do not reset its usage, dates or minimum here.
SELECT code, discount_type, discount_value, min_order_value, max_discount_amount,
       used_count, usage_limit, start_at, end_at, active
FROM promotions WHERE code = 'ECO50K';
