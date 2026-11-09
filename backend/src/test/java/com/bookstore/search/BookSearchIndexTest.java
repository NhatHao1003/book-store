package com.bookstore.search;

import com.bookstore.dto.ApiDtos.BookResponse;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.util.*;
import java.util.stream.IntStream;

import static com.bookstore.search.HybridSearchRankerTest.book;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BookSearchIndexTest {
    static SemanticSearchProperties properties() {
        return new SemanticSearchProperties(true, "http://localhost:11434", "embeddinggemma", "test-revision",
                768, 0.5, 5000, 60000, 15, 0);
    }

    static final class Catalog extends SearchCatalog {
        List<BookResponse> books = List.of();

        Catalog() {
            super(null, null);
        }

        @Override
        public List<BookResponse> snapshot(int limit) {
            return books;
        }
    }

    /** Bảng giả giữ document qua restart đối tượng; integration test dùng MariaDB thật. */
    static final class Fixture {
        final Catalog catalog = new Catalog();
        final Map<String, Document> saved = new LinkedHashMap<>();
        final JdbcTemplate jdbc = mock(JdbcTemplate.class);
        final VectorStore store = mock(VectorStore.class);
        final DefaultListableBeanFactory beans = new DefaultListableBeanFactory();
        int embedded;
        int batches;
        int failAtBatch = Integer.MAX_VALUE;

        @SuppressWarnings("unchecked")
        Fixture() {
            beans.registerSingleton("vectorStore", store);
            when(jdbc.query(anyString(), any(RowMapper.class), eq(5001))).thenAnswer(invocation -> {
                RowMapper<Object> mapper = invocation.getArgument(1);
                var result = new ArrayList<Object>();
                for (var document : saved.values()) {
                    var rs = mock(ResultSet.class);
                    when(rs.getString(1)).thenReturn(document.getId());
                    when(rs.getString(2)).thenReturn((String) document.getMetadata().get("contentHash"));
                    when(rs.getString(3)).thenReturn((String) document.getMetadata().get("modelSignature"));
                    result.add(mapper.mapRow(rs, result.size()));
                }
                return result;
            });
            doAnswer(invocation -> {
                if (++batches == failAtBatch) {
                    throw new IllegalStateException("Test provider unavailable");
                }
                List<Document> documents = invocation.getArgument(0);
                documents.forEach(document -> saved.put(document.getId(), document));
                embedded += documents.size();
                return null;
            }).when(store).add(anyList());
            doAnswer(invocation -> {
                List<String> ids = invocation.getArgument(0);
                ids.forEach(saved::remove);
                return null;
            }).when(store).delete(anyList());
        }

        BookSearchIndex index() {
            return new BookSearchIndex(catalog, beans.getBeanProvider(VectorStore.class), jdbc, properties());
        }
    }

    @Test
    void reusesStoredHashesAfterRestartAndReembedsOnlyChangedContent() {
        var fixture = new Fixture();
        fixture.catalog.books = List.of(book(1, "Thói quen", "Nội dung đầu tiên"));
        var index = fixture.index();
        assertEquals("INDEXING", index.check(fixture.catalog.books).status());
        index.refresh();
        fixture.index().refresh();
        assertEquals(1, fixture.embedded);
        assertEquals("READY", fixture.index().check(fixture.catalog.books).status());
        fixture.catalog.books = List.of(book(1, "Thói quen", "Nội dung đã sửa"));
        assertEquals("INDEXING", index.check(fixture.catalog.books).status());
        index.refresh();
        assertEquals(2, fixture.embedded);
        assertEquals(1, fixture.saved.size());
    }

    @Test
    void priceAndStockDoNotReembedButInactiveBooksAreRemoved() {
        var fixture = new Fixture();
        var original = book(1, "Sách", "Nội dung");
        fixture.catalog.books = List.of(original);
        var index = fixture.index();
        index.refresh();
        fixture.catalog.books = List.of(new BookResponse(original.id(), original.title(), original.author(),
                original.publisher(), original.category(), original.categoryId(), original.price().add(java.math.BigDecimal.TEN),
                original.originalPrice(), 0, original.coverUrl(), original.rating(), original.description(), false, false));
        index.refresh();
        assertEquals(1, fixture.embedded);
        fixture.catalog.books = List.of();
        index.refresh();
        assertTrue(fixture.saved.isEmpty());
    }

    @Test
    void resumesSuccessfulBatchesAndDoesNotAcceptAnOldModelSignature() {
        var fixture = new Fixture();
        fixture.catalog.books = IntStream.rangeClosed(1, 17).mapToObj(id -> book(id, "Sách " + id, "Nội dung")).toList();
        fixture.failAtBatch = 2;
        var index = fixture.index();
        index.refresh();
        assertEquals(16, fixture.embedded);
        assertEquals("INDEXING", index.check(fixture.catalog.books).status());
        fixture.index().refresh();
        assertEquals(17, fixture.embedded);
        assertEquals("READY", index.check(fixture.catalog.books).status());
        var document = fixture.saved.values().iterator().next();
        document.getMetadata().put("modelSignature", "gemini-old-model");
        assertEquals("INDEXING", index.check(fixture.catalog.books).status());
        index.refresh();
        assertEquals(18, fixture.embedded);
    }

    @Test
    void disabledIndexNeverTouchesTheDatabaseOrProvider() {
        var settings = properties();
        var disabled = new SemanticSearchProperties(false, settings.baseUrl(), settings.model(), settings.modelRevision(),
                settings.dimensions(), settings.minSimilarity(), settings.maxBooks(), settings.refreshMs(), 15, 0);
        var jdbc = mock(JdbcTemplate.class);
        var beans = new DefaultListableBeanFactory();
        var index = new BookSearchIndex(new Catalog(), beans.getBeanProvider(VectorStore.class), jdbc, disabled);
        index.refresh();
        verifyNoInteractions(jdbc);
    }

    @Test
    void oversizedCatalogUsesKeywordFallbackEvenForAFilteredSubset() {
        var fixture = new Fixture();
        fixture.catalog.books = IntStream.rangeClosed(1, 5001).mapToObj(id -> book(id, "Sách " + id, "")).toList();
        var index = fixture.index();
        index.refresh();
        assertEquals("INDEX_LIMIT", index.check(fixture.catalog.books.subList(0, 1)).status());
        verifyNoInteractions(fixture.store);
    }

    @Test
    void embedsOnlyCatalogTextAndRebuildsWhenTheCategoryChanges() {
        var fixture = new Fixture();
        var economics = HybridSearchRankerTest.inCategory(book(6, "Tư Bản Thế Kỷ 21", "Mô tả gốc"),
                "Kinh Doanh & Khởi Nghiệp");
        fixture.catalog.books = List.of(economics);
        var index = fixture.index();
        index.refresh();
        var text = fixture.saved.get(BookSearchIndex.documentId(6)).getText();
        assertFalse(text.contains("Chủ đề tìm kiếm:"));
        assertFalse(text.contains("kinh tế"));
        assertTrue(text.contains("Thể loại: Kinh Doanh & Khởi Nghiệp"));
        assertTrue(text.contains("Mô tả gốc"));
        fixture.catalog.books = List.of(HybridSearchRankerTest.inCategory(economics, "Văn Học & Tiểu Thuyết"));
        assertEquals("INDEXING", index.check(fixture.catalog.books).status());
        index.refresh();
        assertEquals(2, fixture.embedded);
        assertFalse(fixture.saved.get(BookSearchIndex.documentId(6)).getText().contains("kinh tế"));
    }
}
