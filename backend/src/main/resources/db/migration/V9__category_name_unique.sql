-- Manual MariaDB upgrade: run scripts/category-promotion-check.sql and back up first.
-- Stop on errors; never use --force. Do not rerun either resetting install script.
DELIMITER $$
CREATE PROCEDURE migrate_category_name_v9()
BEGIN
    IF EXISTS (SELECT 1 FROM categories GROUP BY TRIM(name) HAVING COUNT(*) > 1)
       OR EXISTS (SELECT 1 FROM categories WHERE name IS NULL OR TRIM(name) = ''
                  OR OCTET_LENGTH(name) <> OCTET_LENGTH(TRIM(name))
                  OR name REGEXP '^[[:space:][:cntrl:]]|[[:space:][:cntrl:]]$') THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'V9 stopped: resolve category names reported by preflight; no data was changed';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'categories' AND NON_UNIQUE = 0
        GROUP BY INDEX_NAME
        HAVING COUNT(*) = 1 AND MAX(COLUMN_NAME) = 'name' AND MAX(SUB_PART) IS NULL
    ) THEN
        ALTER TABLE categories ADD CONSTRAINT uk_categories_name UNIQUE (name);
    END IF;
END$$
DELIMITER ;
CALL migrate_category_name_v9();
DROP PROCEDURE migrate_category_name_v9;
