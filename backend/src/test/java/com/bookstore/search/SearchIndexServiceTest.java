package com.bookstore.search;

import com.bookstore.dto.ApiDtos.BookResponse;
import com.bookstore.entity.Book;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.repository.BookRepository;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SearchIndexServiceTest {
    @Test
    @SuppressWarnings("unchecked")
    void batchesSeventeenBooksAndSkipsUnchangedHashesAfterRestart() {
        var books = mock(BookRepository.class);
        var mapper = mock(CatalogMapper.class);
        var jdbc = mock(JdbcTemplate.class);
        var store = mock(VectorStore.class);
        var transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("store", store);
        var snapshot = new java.util.ArrayList<Book>();
        for (int id = 1; id <= 17; id++) {
            var book = new Book();
            book.id = id;
            snapshot.add(book);
            when(mapper.book(book)).thenReturn(new BookResponse(id, "Java " + id, "", "", "Lập trình", 1,
                    BigDecimal.TEN, BigDecimal.TEN, 1, "", BigDecimal.ZERO, "Mô tả thật", false, false, 0));
        }
        when(books.findByStatusOrderByIdAsc(eq("ACTIVE"), any(Pageable.class))).thenReturn(snapshot);
        var persisted = new java.util.LinkedHashMap<String, Document>();
        doAnswer(call -> {
            List<Document> documents = call.getArgument(0);
            assertTrue(documents.size() <= 16);
            documents.forEach(document -> persisted.put(document.getId(), document));
            return null;
        }).when(store).add(anyList());
        when(jdbc.query(anyString(), any(RowMapper.class))).thenAnswer(call -> {
            var rows = new java.util.ArrayList<Object>();
            RowMapper<?> rowMapper = call.getArgument(1);
            for (var document : persisted.values()) {
                var rs = mock(java.sql.ResultSet.class);
                when(rs.getString(1)).thenReturn(document.getId());
                when(rs.getString(2)).thenReturn((String) document.getMetadata().get("contentHash"));
                rows.add(rowMapper.mapRow(rs, rows.size()));
            }
            return rows;
        });
        var settings = new SearchConfiguration.Properties(true, 0.65, 15);
        var index = new SearchIndexService(books, mapper, transactions,
                beans.getBeanProvider(VectorStore.class), jdbc, settings);
        index.refresh();
        assertEquals(17, index.state().count());
        verify(store, times(2)).add(anyList());
        var restarted = new SearchIndexService(books, mapper, transactions,
                beans.getBeanProvider(VectorStore.class), jdbc, settings);
        restarted.refresh();
        assertEquals("READY", restarted.state().status());
        verify(store, times(2)).add(anyList());
        snapshot.removeLast();
        restarted.refresh();
        assertEquals(16, restarted.state().count());
        verify(store).delete(List.of(SearchIndexService.documentId(17)));
    }

    @Test
    @SuppressWarnings("unchecked")
    void buildsDocumentAndDoesNotDeleteOldVectorsWhenEmbeddingFails() {
        var books = mock(BookRepository.class);
        var mapper = mock(CatalogMapper.class);
        var jdbc = mock(JdbcTemplate.class);
        var store = mock(VectorStore.class);
        var transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("store", store);
        var book = new Book();
        var dto = new BookResponse(1, "Java", "Tác giả", "NXB", "Lập trình", 1,
                BigDecimal.TEN, BigDecimal.TEN, 1, "", BigDecimal.ZERO,
                "<p>Học lập trình từ đầu</p>", false, false, 0);
        when(books.findByStatusOrderByIdAsc(eq("ACTIVE"), any(Pageable.class))).thenReturn(List.of(book));
        when(mapper.book(book)).thenReturn(dto);
        when(jdbc.query(anyString(), any(RowMapper.class))).thenAnswer(invocation -> {
            var rs = mock(java.sql.ResultSet.class);
            when(rs.getString(1)).thenReturn("00000000-0000-0000-0000-000000000001");
            when(rs.getString(2)).thenReturn("old-hash");
            return List.of(((RowMapper<?>) invocation.getArgument(1)).mapRow(rs, 0));
        });
        var index = new SearchIndexService(books, mapper, transactions,
                beans.getBeanProvider(VectorStore.class), jdbc, new SearchConfiguration.Properties(true, 0.65, 15));
        assertEquals("INDEXING", index.state().status());
        doThrow(new IllegalStateException("rate limit")).when(store).add(anyList());
        index.refresh();
        assertEquals("UNAVAILABLE", index.state().status());
        verify(store, never()).delete(anyList());

        doNothing().when(store).add(anyList());
        index.refresh();
        assertEquals("READY", index.state().status());
        assertEquals(1, index.state().count());
        var docs = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(store, times(2)).add(docs.capture());
        var document = (Document) docs.getValue().getFirst();
        assertEquals(1, document.getMetadata().get("bookId"));
        assertTrue(document.getText().contains("Học lập trình từ đầu"));
        assertFalse(document.getText().contains("<p>"));
        assertTrue(document.getText().contains("Tên sách: Java"));
        assertTrue(document.getText().contains("Thể loại: Lập trình"));
        assertTrue(document.getText().contains("Tác giả: Tác giả"));
        assertTrue(document.getText().contains("Nhà xuất bản: NXB"));
        verify(store).delete(anyList());
    }

    @Test
    void disabledIndexDoesNotReadDatabase() {
        var books = mock(BookRepository.class);
        var jdbc = mock(JdbcTemplate.class);
        var index = new SearchIndexService(books, mock(CatalogMapper.class), mock(PlatformTransactionManager.class),
                new DefaultListableBeanFactory().getBeanProvider(VectorStore.class), jdbc,
                new SearchConfiguration.Properties(false, 0.65, 15));
        index.refresh();
        verifyNoInteractions(books, jdbc);
    }
}
