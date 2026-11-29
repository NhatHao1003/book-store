package com.bookstore.statistics;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import java.sql.DriverManager;
import static org.junit.jupiter.api.Assertions.*;

class StoreStatisticsMigrationTest {
    @Test
    void backfillsOnlyRecordedDeliveryDatesAndCanBeRerun() throws Exception {
        try (var connection = DriverManager.getConnection("jdbc:h2:mem:statistics_migration;MODE=MySQL", "sa", "");
             var sql = connection.createStatement()) {
            sql.execute("CREATE TABLE orders(id BIGINT PRIMARY KEY,status VARCHAR(32),payment_status VARCHAR(32),payment_method VARCHAR(32),paid_at TIMESTAMP)");
            sql.execute("CREATE TABLE order_status_history(order_id BIGINT,status VARCHAR(32),changed_at TIMESTAMP)");
            sql.execute("INSERT INTO orders VALUES(1,'DELIVERED','PAID','COD',NULL),(2,'DELIVERED','PAID','SEPAY','2026-11-01 00:00:00'),(3,'DELIVERED','PAID','COD',NULL),(4,'PENDING','UNPAID','COD',NULL)");
            sql.execute("INSERT INTO order_status_history VALUES(1,'DELIVERED','2026-11-02 00:00:00'),(1,'DELIVERED','2026-11-03 00:00:00'),(2,'DELIVERED','2026-11-04 00:00:00')");
            var migration = new ClassPathResource("db/migration/V10__store_statistics.sql");
            ScriptUtils.executeSqlScript(connection, migration);
            ScriptUtils.executeSqlScript(connection, migration);
            try (var rows = sql.executeQuery("SELECT id,completed_at,paid_at FROM orders ORDER BY id")) {
                assertTrue(rows.next()); assertEquals("2026-11-02 00:00:00.0", rows.getTimestamp(2).toString());
                assertEquals(rows.getTimestamp(2), rows.getTimestamp(3));
                assertTrue(rows.next()); assertEquals("2026-11-01 00:00:00.0", rows.getTimestamp(3).toString());
                assertTrue(rows.next()); assertNull(rows.getTimestamp(2)); assertNull(rows.getTimestamp(3));
                assertTrue(rows.next()); assertNull(rows.getTimestamp(2)); assertNull(rows.getTimestamp(3));
            }
        }
    }
}
