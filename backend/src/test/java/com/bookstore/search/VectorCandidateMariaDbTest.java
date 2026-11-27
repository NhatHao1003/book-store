package com.bookstore.search;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Opt-in local, dedicated test database; temporary tables never touch persistent catalog data. */
@EnabledIfEnvironmentVariable(named = "HYBRID_VECTOR_TEST_DB_URL", matches = ".+")
class VectorCandidateMariaDbTest {
    @Test
    @SuppressWarnings("unchecked")
    void liveFiltersPrecedeLimitAndExplainUsesTheSamePreparedQuery() {
        String url = System.getenv("HYBRID_VECTOR_TEST_DB_URL");
        var uri = java.net.URI.create(url.substring(5));
        if (!url.startsWith("jdbc:mariadb://") || !List.of("localhost", "127.0.0.1").contains(uri.getHost())
                || !"/ecobook_test".equals(uri.getPath())) {
            throw new IllegalStateException("Only localhost ecobook_test is allowed");
        }
        try (var datasource = new SingleConnectionDataSource(url,
                System.getenv("HYBRID_VECTOR_TEST_DB_USER"), System.getenv("HYBRID_VECTOR_TEST_DB_PASSWORD"), true)) {
            var jdbc = spy(new JdbcTemplate(datasource));
            jdbc.execute("CREATE TEMPORARY TABLE books (id INT PRIMARY KEY, status VARCHAR(32), category_id INT, price DECIMAL(12,2), stock_quantity INT)");
            jdbc.execute("CREATE TEMPORARY TABLE book_search_vectors_gemini (id UUID PRIMARY KEY, metadata JSON, embedding VECTOR(768))");
            float[] embedding = new float[768]; embedding[0] = 1;
            String vector = Arrays.toString(embedding);
            for (int id = 1; id <= 125; id++) {
                jdbc.update("INSERT INTO books VALUES (?, 'ACTIVE', 2, 10, ?)", id, id > 120 ? 1 : 0);
                jdbc.update("INSERT INTO book_search_vectors_gemini VALUES (?, ?, VEC_FromText(?))",
                        UUID.randomUUID().toString(), "{\"bookId\":" + id + "}", vector);
            }
            for (String metadata : List.of("{\"bookId\":121}", "{\"bookId\":\"121garbage\"}", "{\"bookId\":9999}", "{\"bookId\":121.5}")) {
                jdbc.update("INSERT INTO book_search_vectors_gemini VALUES (?, ?, VEC_FromText(?))", UUID.randomUUID().toString(), metadata, vector);
            }
            var repository = new VectorCandidateRepository(jdbc);
            var filters = new SearchDtos.BookFilters(2, java.math.BigDecimal.ZERO, java.math.BigDecimal.TEN, true);
            assertEquals(List.of(121, 122, 123), repository.find(embedding, filters, .45, 3));
            var sql = org.mockito.ArgumentCaptor.forClass(String.class);
            var args = org.mockito.ArgumentCaptor.forClass(Object[].class);
            verify(jdbc).query(sql.capture(), any(RowMapper.class), args.capture());
            System.out.println("Hybrid vector SQL EXPLAIN (temporary fixture; no ANN index claim): "
                    + jdbc.queryForList("EXPLAIN " + sql.getValue(), args.getValue()));
            jdbc.update("UPDATE books SET status = 'INACTIVE' WHERE id = 121");
            jdbc.update("UPDATE books SET price = 11 WHERE id = 122");
            jdbc.update("UPDATE books SET category_id = 3 WHERE id = 123");
            jdbc.update("UPDATE books SET stock_quantity = 0 WHERE id = 124");
            assertEquals(List.of(125), repository.find(embedding, filters, .45, 101));
        }
    }
}
