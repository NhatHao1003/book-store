-- NEW DATABASE ONLY. Run MariaDB CLI from repository root, then:
-- SOURCE backend/scripts/bootstrap.sql;
-- WARNING: backend/database.sql resets ecobook_db. Never use this file to upgrade live data.
SOURCE backend/database.sql;
USE ecobook_db;
SOURCE backend/src/main/resources/db/migration/V2__gemini_search_vectors.sql;
SOURCE backend/src/main/resources/db/migration/V3__activity_events.sql;
SOURCE backend/src/main/resources/db/migration/V4__book_reviews.sql;
SOURCE backend/src/main/resources/db/migration/V5__persistent_carts.sql;
SOURCE backend/src/main/resources/db/migration/V6__customer_accounts.sql;
SOURCE backend/src/main/resources/db/migration/V7__book_review_data.sql;
SOURCE backend/src/main/resources/db/migration/V8__sepay_payments.sql;
SOURCE backend/src/main/resources/db/migration/V9__category_name_unique.sql;
SOURCE backend/src/main/resources/db/migration/V10__store_statistics.sql;
