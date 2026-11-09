package com.bookstore.search;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

import java.util.List;

import static com.bookstore.search.HybridSearchRankerTest.book;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Opt-in: ghi/xóa chỉ trong database ecobook_vector_test, dùng Ollama thật. */
@EnabledIfEnvironmentVariable(named = "VECTOR_TEST_DB_URL", matches = ".+")
class MariaDbVectorIntegrationTest {
    JdbcTemplate jdbc;
    VectorStore store;
    EmbeddingModel model;
    BookSearchIndexTest.Catalog catalog;
    DefaultListableBeanFactory beans;
    BookSearchIndex index;

    @BeforeEach
    void prepareIsolatedDatabase() {
        String url = System.getenv("VECTOR_TEST_DB_URL");
        if (!url.matches("jdbc:mariadb://(?:localhost|127\\.0\\.0\\.1):[0-9]+/ecobook_vector_test(?:\\?.*)?")) {
            throw new IllegalStateException("Vector tests require a local, dedicated ecobook_vector_test database");
        }
        var datasource = new DriverManagerDataSource(url, System.getenv("VECTOR_TEST_DB_USER"),
                System.getenv("VECTOR_TEST_DB_PASSWORD"));
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V1__book_search_vectors.sql"))
                .execute(datasource);
        jdbc = new JdbcTemplate(datasource);
        jdbc.execute("TRUNCATE TABLE book_search_vectors");
        var configuration = new SearchConfiguration();
        var settings = BookSearchIndexTest.properties();
        model = spy(configuration.embeddingModel(settings));
        store = configuration.vectorStore(jdbc, model, settings);
        catalog = new BookSearchIndexTest.Catalog();
        beans = new DefaultListableBeanFactory();
        beans.registerSingleton("vectorStore", store);
        index = new BookSearchIndex(catalog, beans.getBeanProvider(VectorStore.class), jdbc, settings);
        catalog.books = List.of(book(1, "Java cho người mới", "Học lập trình Java từ đầu, biến, vòng lặp và hướng đối tượng."),
                book(2, "Bếp gia đình", "Công thức nấu ăn ngon, món canh và món kho cho bữa cơm."));
    }

    @AfterEach
    void clearTestVectors() {
        if (jdbc != null) {
            jdbc.execute("TRUNCATE TABLE book_search_vectors");
        }
    }

    @Test
    void indexesPersistsSearchesAndDeletesWithRealOllamaAndMariaDb() {
        index.refresh();
        assertEquals("READY", index.check(catalog.books).status());
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM book_search_vectors", Integer.class));
        verify(model, times(1)).call(any());

        var restarted = new BookSearchIndex(catalog, beans.getBeanProvider(VectorStore.class), jdbc,
                BookSearchIndexTest.properties());
        restarted.refresh();
        verify(model, times(1)).call(any());

        var results = store.similaritySearch(SearchRequest.builder().query("học lập trình cho người mới")
                .topK(2).similarityThreshold(0).build());
        assertFalse(results.isEmpty());
        assertEquals(BookSearchIndex.documentId(1), results.getFirst().getId());
        assertTrue(results.getFirst().getScore() > 0);

        var filters = new FilterExpressionBuilder();
        var filtered = store.similaritySearch(SearchRequest.builder().query("học lập trình")
                .topK(2).similarityThreshold(0).filterExpression(filters.eq("bookId", 2).build()).build());
        assertEquals(1, filtered.size());
        assertEquals(BookSearchIndex.documentId(2), filtered.getFirst().getId());

        catalog.books = List.of(book(1, "Java cho người mới", "Nội dung mới: Java nâng cao, generic, collections."));
        index.refresh();
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM book_search_vectors", Integer.class));
        assertEquals("READY", index.check(catalog.books).status());
        assertTrue(jdbc.queryForObject("SELECT content FROM book_search_vectors", String.class).contains("generic"));
    }

    @Test
    void missingVectorTableFallsBackWithoutBreakingCatalogSearch() {
        jdbc.execute("DROP TABLE book_search_vectors");
        var search = new SemanticBookSearch(index, beans.getBeanProvider(VectorStore.class),
                BookSearchIndexTest.properties());
        assertEquals("UNAVAILABLE", search.search("Java", catalog.books).metadata().status());
        new ResourceDatabasePopulator(new ClassPathResource("db/migration/V1__book_search_vectors.sql"))
                .execute(jdbc.getDataSource());
    }
}
