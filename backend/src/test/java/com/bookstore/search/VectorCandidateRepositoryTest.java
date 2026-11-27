package com.bookstore.search;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import java.math.BigDecimal;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class VectorCandidateRepositoryTest {
    @Test
    @SuppressWarnings("unchecked")
    void bindsLiveFiltersAndDistanceBeforeDeterministicBoundedLimit() {
        var jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of(7));
        var repository = new VectorCandidateRepository(jdbc);
        float[] vector = new float[768]; vector[0] = 1;
        assertEquals(List.of(7), repository.find(vector,
                new SearchDtos.BookFilters(2, BigDecimal.TEN, BigDecimal.valueOf(20), true), .45, 101));
        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        var args = org.mockito.ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).query(sql.capture(), any(RowMapper.class), args.capture());
        String query = sql.getValue();
        assertTrue(query.contains("JOIN books b"));
        assertTrue(query.contains("JSON_TYPE"));
        assertTrue(query.contains("b.stock_quantity > 0"));
        assertTrue(query.indexOf("b.category_id = ?") < query.indexOf("LIMIT ?"));
        assertTrue(query.indexOf("b.price >= ?") < query.indexOf("LIMIT ?"));
        assertTrue(query.contains("GROUP BY b.id"));
        assertTrue(query.contains("ORDER BY distance ASC, b.id ASC"));
        assertEquals(101, args.getValue()[args.getValue().length - 1]);
        assertEquals(.55, (Double) args.getValue()[args.getValue().length - 2], .00001);
        assertTrue(java.util.Arrays.asList(args.getValue()).contains(BigDecimal.TEN));
        assertFalse(query.contains("20.0"));
    }

    @Test
    void rejectsInvalidEmbeddingAndUnboundedLimitBeforeSql() {
        var jdbc = mock(JdbcTemplate.class);
        var repository = new VectorCandidateRepository(jdbc);
        var filters = new SearchDtos.BookFilters(null, null, null, false);
        assertThrows(IllegalArgumentException.class, () -> repository.find(new float[2], filters, .45, 101));
        assertThrows(IllegalArgumentException.class, () -> repository.find(new float[768], filters, .45, 102));
        float[] vector = new float[768]; vector[0] = Float.NaN;
        assertThrows(IllegalArgumentException.class, () -> repository.find(vector, filters, .45, 1));
        verifyNoInteractions(jdbc);
    }
}
