package com.bookstore.admin;

import com.bookstore.CommerceApiTest.TestDatabaseGuard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.env.MapPropertySource;
import java.nio.file.*;
import java.sql.*;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Opt-in only: owns temporary test tables in an otherwise empty dedicated ecobook_test schema. */
@EnabledIfEnvironmentVariable(named="TEST_DB_URL",matches=".+")
class CategoryMariaDbIntegrityTest {
    @Test void v9RejectsLegacyConflictsAndEnforcesCollationAndForeignKey() throws Exception {
        String url=System.getenv("TEST_DB_URL");
        try(var context=new GenericApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("isolated-test",Map.of("spring.datasource.url",url)));
            new TestDatabaseGuard().initialize(context);
        }
        assumeTrue(url.startsWith("jdbc:mariadb:"),"This check requires MariaDB, not H2");
        Class.forName(System.getenv().getOrDefault("TEST_DB_DRIVER","org.mariadb.jdbc.Driver"));
        try(var connection=DriverManager.getConnection(url,System.getenv().getOrDefault("TEST_DB_USER","root"),
                System.getenv().getOrDefault("TEST_DB_PASSWORD",""));var sql=connection.createStatement()) {
            try(var existing=sql.executeQuery("SELECT COUNT(*) FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME IN ('categories','books')")) {
                existing.next();assumeTrue(existing.getInt(1)==0,"Use an empty ecobook_test schema; existing tables are never reset");
            }
            try(var existing=sql.executeQuery("SELECT COUNT(*) FROM information_schema.ROUTINES WHERE ROUTINE_SCHEMA=DATABASE() AND ROUTINE_NAME='migrate_category_name_v9'")) {
                existing.next();assumeTrue(existing.getInt(1)==0,"Existing migration routine is never overwritten");
            }
            boolean categoryCreated=false,booksCreated=false,routineCreated=false;
            try {
                sql.execute("CREATE TABLE categories (id INT PRIMARY KEY AUTO_INCREMENT,name VARCHAR(150) NOT NULL,slug VARCHAR(150) NOT NULL UNIQUE) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci");
                categoryCreated=true;
                sql.execute("INSERT INTO categories(name,slug) VALUES ('Cinema','cinema'),(' cinema ','duplicate')");
                String migration=Files.readString(Path.of("src/main/resources/db/migration/V9__category_name_unique.sql"));
                String routine=migration.substring(migration.indexOf("CREATE PROCEDURE"),migration.indexOf("END$$")+3);
                sql.execute(routine);routineCreated=true;
                assertEquals("45000",assertThrows(SQLException.class,()->sql.execute("CALL migrate_category_name_v9()")).getSQLState());
                try(var count=sql.executeQuery("SELECT COUNT(*) FROM categories")) { count.next();assertEquals(2,count.getInt(1)); }
                sql.execute("DELETE FROM categories WHERE slug='duplicate'");
                sql.execute("INSERT INTO categories(name,slug) VALUES (CONCAT(CHAR(9),'Tabbed',CHAR(10)),'control-boundary')");
                assertEquals("45000",assertThrows(SQLException.class,()->sql.execute("CALL migrate_category_name_v9()")).getSQLState());
                try(var count=sql.executeQuery("SELECT COUNT(*) FROM categories WHERE slug='control-boundary'")) { count.next();assertEquals(1,count.getInt(1)); }
                sql.execute("DELETE FROM categories WHERE slug='control-boundary'");
                sql.execute("CALL migrate_category_name_v9()");
                sql.execute("CALL migrate_category_name_v9()");
                assertIntegrityConflict(sql,"INSERT INTO categories(name,slug) VALUES ('cinema','case-variant')");
                assertIntegrityConflict(sql,"INSERT INTO categories(name,slug) VALUES ('Cinéma','accent-variant')");
                sql.execute("CREATE TABLE books (id INT PRIMARY KEY,category_id INT NOT NULL,CONSTRAINT fk_category_test FOREIGN KEY(category_id) REFERENCES categories(id) ON DELETE RESTRICT) ENGINE=InnoDB");
                booksCreated=true;
                sql.execute("INSERT INTO books(id,category_id) SELECT 1,id FROM categories WHERE slug='cinema'");
                assertIntegrityConflict(sql,"DELETE FROM categories WHERE slug='cinema'");
            } finally {
                if(booksCreated) sql.execute("DROP TABLE books");
                if(categoryCreated) sql.execute("DROP TABLE categories");
                if(routineCreated) sql.execute("DROP PROCEDURE migrate_category_name_v9");
            }
        }
    }
    private void assertIntegrityConflict(Statement sql,String statement) {
        assertTrue(assertThrows(SQLException.class,()->sql.execute(statement)).getSQLState().startsWith("23"));
    }
}
