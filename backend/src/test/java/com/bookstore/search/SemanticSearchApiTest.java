package com.bookstore.search;

import com.bookstore.CommerceApiTest;
import com.bookstore.entity.Book;
import com.bookstore.entity.Category;
import com.bookstore.repository.BookRepository;
import com.bookstore.repository.CategoryRepository;
import org.junit.jupiter.api.*;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.config.import=", "spring.datasource.url=jdbc:h2:mem:ecobook_search_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=", "ADMIN_PASSWORD=", "app.search.semantic.enabled=true",
        "app.search.semantic.initial-delay-ms=3600000"})
@AutoConfigureMockMvc
@ContextConfiguration(initializers = CommerceApiTest.TestDatabaseGuard.class)
class SemanticSearchApiTest {
    @Autowired MockMvc mvc;
    @Autowired BookRepository books;
    @Autowired CategoryRepository categories;
    @Autowired jakarta.persistence.EntityManager entities;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactions;
    @MockitoBean SearchIndexService index;
    @MockitoBean VectorStore store;
    Book first;
    Book second;

    @BeforeEach
    void seed() {
        books.deleteAll();
        var category = new Category();
        category.name = "Test " + UUID.randomUUID();
        category.slug = UUID.randomUUID().toString();
        categories.save(category);
        first = save("Java cơ bản", category, 100000, 5, "ACTIVE");
        second = save("SQL thực hành", category, 200000, 0, "ACTIVE");
        when(index.state()).thenReturn(new SearchIndexService.State("READY", 2));
        when(store.similaritySearch(any(org.springframework.ai.vectorstore.SearchRequest.class)))
                .thenReturn(List.of(document(first.id, 0.8), document(second.id, 0.9)));
    }

    Book save(String title, Category category, int price, int stock, String status) {
        var book = new Book();
        book.title = title;
        book.category = category;
        book.price = BigDecimal.valueOf(price);
        book.originalPrice = book.price;
        book.stock = stock;
        book.status = status;
        book.description = "Hướng dẫn học từ đầu";
        book.coverUrl = "";
        book.rating = BigDecimal.ZERO;
        return books.save(book);
    }

    Document document(int id, double score) {
        return Document.builder().id(SearchIndexService.documentId(id)).text("book")
                .metadata(Map.of("bookId", id)).score(score).build();
    }

    @Test
    void keywordUsesSqlPaginationAndNeverCallsAiEvenWhenEmpty() throws Exception {
        mvc.perform(get("/api/books").param("q", "Java").param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.search.mode").value("keyword"))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(first.id));
        mvc.perform(get("/api/books").param("q", "không có"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get("/api/books").param("q", "%"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get("/api/books").param("sort", "price_asc").param("page", "1").param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].id").value(second.id));
        verifyNoInteractions(store, index);
    }

    @Test
    void keywordSearchesAuthorPublisherCategoryAndDescription() throws Exception {
        new org.springframework.transaction.support.TransactionTemplate(transactions).executeWithoutResult(status -> {
            var author = new com.bookstore.entity.Author();
            author.name = "Tác giả kiểm thử riêng";
            entities.persist(author);
            var publisher = new com.bookstore.entity.Publisher();
            publisher.name = "Nhà xuất bản kiểm thử riêng";
            entities.persist(publisher);
            first.author = author;
            first.publisher = publisher;
            first.description = "Nội dung về thiết kế phần mềm";
            books.saveAndFlush(first);
        });
        for (String query : List.of("Tác giả kiểm thử riêng", "Nhà xuất bản kiểm thử riêng", "thiết kế phần mềm")) {
            mvc.perform(get("/api/books").param("q", query))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1))
                    .andExpect(jsonPath("$.items[0].id").value(first.id));
        }
        mvc.perform(get("/api/books").param("q", first.category.name))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(2));
        verifyNoInteractions(store, index);
    }

    @Test
    void semanticHasNoPaginationAndFiltersBeforeLimit() throws Exception {
        var documents = new ArrayList<Document>();
        IntStream.range(0, 20).forEach(i -> documents.add(document(100000 + i, 0.99)));
        documents.add(document(first.id, 0.8));
        documents.add(document(first.id, 0.7));
        when(index.state()).thenReturn(new SearchIndexService.State("READY", 22));
        when(store.similaritySearch(any(org.springframework.ai.vectorstore.SearchRequest.class))).thenReturn(documents);
        mvc.perform(get("/api/books").param("mode", "semantic").param("q", "học từ đầu")
                        .param("maxPrice", "150000").param("inStock", "true").param("sort", "invalid")
                        .param("page", "-1").param("size", "0"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.search.mode").value("semantic"))
                .andExpect(jsonPath("$.limit").value(20)).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(first.id))
                .andExpect(jsonPath("$.totalItems").doesNotExist()).andExpect(jsonPath("$.page").doesNotExist());
        var request = org.mockito.ArgumentCaptor.forClass(org.springframework.ai.vectorstore.SearchRequest.class);
        verify(store).similaritySearch(request.capture());
        assertEquals(22, request.getValue().getTopK());
    }

    @Test
    void semanticKeepsScoreOrderAndReadsCurrentCatalogAfterApi() throws Exception {
        mvc.perform(get("/api/books").param("mode", "semantic").param("q", "học"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(second.id));
        when(store.similaritySearch(any(org.springframework.ai.vectorstore.SearchRequest.class))).thenAnswer(invocation -> {
            second.status = "INACTIVE";
            books.saveAndFlush(second);
            first.price = BigDecimal.valueOf(120000);
            books.saveAndFlush(first);
            return List.of(document(second.id, 0.99), document(first.id, 0.8));
        });
        mvc.perform(get("/api/books").param("mode", "semantic").param("q", "học"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].price").value(120000));
    }

    @Test
    void errorsNeverSilentlyReturnKeywordResults() throws Exception {
        when(index.state()).thenReturn(new SearchIndexService.State("INDEXING", 0));
        mvc.perform(get("/api/books").param("mode", "semantic").param("q", "Java"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("SEMANTIC_INDEXING"));
        when(index.state()).thenReturn(new SearchIndexService.State("READY", 2));
        when(store.similaritySearch(any(org.springframework.ai.vectorstore.SearchRequest.class)))
                .thenThrow(new IllegalStateException("provider secret must not leak"));
        mvc.perform(get("/api/books").param("mode", "semantic").param("q", "Java"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("SEMANTIC_UNAVAILABLE"))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("secret"))));
    }

    @Test
    void validatesModesQueryAndFilters() throws Exception {
        mvc.perform(get("/api/books").param("mode", "wrong")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/books").param("mode", "semantic").param("q", " ")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/books").param("categoryId", "-1")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/books").param("minPrice", "200").param("maxPrice", "100")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/books").param("q", "x".repeat(501))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/books").param("size", "49")).andExpect(status().isBadRequest());
    }

    @Test
    void semanticReturnsAtMostTwentyBooksWithoutCountingPages() throws Exception {
        var category = first.category;
        var documents = new ArrayList<Document>();
        for (int i = 0; i < 25; i++) {
            var book = save("Sách " + i, category, 100000, 1, "ACTIVE");
            documents.add(document(book.id, 0.9));
        }
        when(index.state()).thenReturn(new SearchIndexService.State("READY", 27));
        when(store.similaritySearch(any(org.springframework.ai.vectorstore.SearchRequest.class))).thenReturn(documents);
        mvc.perform(get("/api/books").param("mode", "semantic").param("q", "sách hay"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(20))
                .andExpect(jsonPath("$.totalPages").doesNotExist());
    }

    @Test
    void emptySemanticResultStaysSemantic() throws Exception {
        when(store.similaritySearch(any(org.springframework.ai.vectorstore.SearchRequest.class))).thenReturn(List.of());
        mvc.perform(get("/api/books").param("mode", "semantic").param("q", "Java"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.search.mode").value("semantic"))
                .andExpect(jsonPath("$.items.length()").value(0));
    }
}
