package com.bookstore.repository;

import com.bookstore.dto.SearchDtos;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import java.util.List;
import java.util.ArrayList;
import java.util.Arrays;

@Repository
public class VectorCandidateRepository {
    private final JdbcTemplate jdbc;

    public VectorCandidateRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<Long> find(float[] embedding, SearchDtos.BookFilters filters, double threshold, int limit) {
        filters.validate();
        if (embedding == null || embedding.length != 768 || limit < 1 || limit > 101
                || !Double.isFinite(threshold) || threshold < 0 || threshold > 1) {
            throw new IllegalArgumentException("Invalid vector candidate request");
        }
        for (float value : embedding) {
            if (!Float.isFinite(value)) throw new IllegalArgumentException("Invalid query vector");
        }
        var sql = new StringBuilder("""
                SELECT b.id, MIN(VEC_DISTANCE_COSINE(v.embedding, VEC_FromText(?))) AS distance
                FROM book_search_vectors_gemini v
                JOIN books b ON b.id = CAST(JSON_UNQUOTE(JSON_EXTRACT(v.metadata, '$.bookId')) AS UNSIGNED)
                WHERE JSON_TYPE(JSON_EXTRACT(v.metadata, '$.bookId')) = 'INTEGER'
                  AND JSON_UNQUOTE(JSON_EXTRACT(v.metadata, '$.bookId')) REGEXP '^[1-9][0-9]{0,18}$'
                  AND CAST(JSON_UNQUOTE(JSON_EXTRACT(v.metadata, '$.bookId')) AS UNSIGNED) <= 9223372036854775807
                  AND b.status = ?
                """);
        var args = new ArrayList<Object>();
        args.add(Arrays.toString(embedding));
        args.add("ACTIVE");
        if (filters.categoryId() != null) { sql.append(" AND b.category_id = ?"); args.add(filters.categoryId()); }
        if (filters.minPrice() != null) { sql.append(" AND b.price >= ?"); args.add(filters.minPrice()); }
        if (filters.maxPrice() != null) { sql.append(" AND b.price <= ?"); args.add(filters.maxPrice()); }
        if (filters.inStock()) sql.append(" AND b.stock_quantity > 0");
        sql.append(" GROUP BY b.id HAVING distance <= ? ORDER BY distance ASC, b.id ASC LIMIT ?");
        args.add(1 - threshold);
        args.add(limit);
        return jdbc.query(sql.toString(), (row, number) -> row.getLong("id"), args.toArray());
    }
}
