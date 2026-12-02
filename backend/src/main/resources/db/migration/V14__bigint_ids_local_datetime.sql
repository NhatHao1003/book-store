-- Run on the selected database after V13, with the backend stopped and a backup.
-- DATETIME values are preserved. TIMESTAMP values retain their displayed wall time
-- in this connection's time_zone; set that session value before running if needed.
-- DDL commits implicitly: on failure, restore the backup before retrying.
CREATE TEMPORARY TABLE v14_statements (
    sequence_id INT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    command LONGTEXT NOT NULL
);
CREATE TEMPORARY TABLE v14_foreign_keys (
    drop_command LONGTEXT NOT NULL,
    add_command LONGTEXT NOT NULL
);

-- Save the actual constraint names and rules, including ON DELETE/ON UPDATE.
INSERT INTO v14_foreign_keys
SELECT CONCAT('ALTER TABLE `', k.TABLE_NAME, '` DROP FOREIGN KEY `', k.CONSTRAINT_NAME, '`'),
       CONCAT('ALTER TABLE `', k.TABLE_NAME, '` ADD CONSTRAINT `', k.CONSTRAINT_NAME,
              '` FOREIGN KEY (`', k.COLUMN_NAME, '`) REFERENCES `', k.REFERENCED_TABLE_NAME,
              '` (`', k.REFERENCED_COLUMN_NAME, '`) ON DELETE ', r.DELETE_RULE,
              ' ON UPDATE ', r.UPDATE_RULE)
FROM information_schema.KEY_COLUMN_USAGE k
JOIN information_schema.REFERENTIAL_CONSTRAINTS r
  ON r.CONSTRAINT_SCHEMA=k.CONSTRAINT_SCHEMA AND r.TABLE_NAME=k.TABLE_NAME
 AND r.CONSTRAINT_NAME=k.CONSTRAINT_NAME
WHERE k.TABLE_SCHEMA=DATABASE() AND k.REFERENCED_TABLE_SCHEMA=DATABASE()
  AND k.REFERENCED_TABLE_NAME IN ('books','categories','authors','publishers')
  AND k.REFERENCED_COLUMN_NAME='id';

INSERT INTO v14_statements(command) SELECT drop_command FROM v14_foreign_keys;

-- All numeric catalog IDs and references, including tables without JPA entities.
INSERT INTO v14_statements(command)
SELECT CONCAT('ALTER TABLE `', TABLE_NAME, '` MODIFY COLUMN `', COLUMN_NAME, '` BIGINT ',
              IF(IS_NULLABLE='YES','NULL','NOT NULL'),
              IF(COLUMN_DEFAULT IS NULL,'',CONCAT(' DEFAULT ',COLUMN_DEFAULT)),
              IF(EXTRA='auto_increment',' AUTO_INCREMENT',''),
              ' COMMENT ', QUOTE(COLUMN_COMMENT))
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA=DATABASE()
  AND DATA_TYPE IN ('tinyint','smallint','mediumint','int','bigint')
  AND ((TABLE_NAME IN ('books','categories','authors','publishers','flash_sales') AND COLUMN_NAME='id')
       OR COLUMN_NAME IN ('book_id','category_id','author_id','publisher_id'));

INSERT INTO v14_statements(command)
SELECT CONCAT('ALTER TABLE `', TABLE_NAME, '` MODIFY COLUMN `', COLUMN_NAME, '` DATETIME(6) ',
              IF(IS_NULLABLE='YES','NULL','NOT NULL'),
              IF(COLUMN_DEFAULT IS NULL,'',CONCAT(' DEFAULT ',COLUMN_DEFAULT)),
              IF(LOWER(EXTRA) LIKE '%on update current_timestamp%',' ON UPDATE CURRENT_TIMESTAMP(6)',''),
              ' COMMENT ', QUOTE(COLUMN_COMMENT))
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA=DATABASE() AND DATA_TYPE='timestamp';

INSERT INTO v14_statements(command) SELECT add_command FROM v14_foreign_keys;

DELIMITER //
CREATE PROCEDURE migrate_v14_types()
BEGIN
    DECLARE finished BOOLEAN DEFAULT FALSE;
    DECLARE ddl LONGTEXT;
    DECLARE statements CURSOR FOR SELECT command FROM v14_statements ORDER BY sequence_id;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET finished=TRUE;
    OPEN statements;
    statement_loop: LOOP
        FETCH statements INTO ddl;
        IF finished THEN LEAVE statement_loop; END IF;
        SET @v14_ddl=ddl;
        PREPARE migration_statement FROM @v14_ddl;
        EXECUTE migration_statement;
        DEALLOCATE PREPARE migration_statement;
    END LOOP;
    CLOSE statements;
END//
DELIMITER ;
CALL migrate_v14_types();
DROP PROCEDURE migrate_v14_types;
DROP TEMPORARY TABLE v14_statements, v14_foreign_keys;
SET @v14_ddl=NULL;
