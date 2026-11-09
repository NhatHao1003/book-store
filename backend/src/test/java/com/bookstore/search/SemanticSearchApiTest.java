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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.List;

import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.config.import=",
        "spring.datasource.url=jdbc:h2:mem:ecobook_semantic_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=", "ADMIN_PASSWORD=",
        "app.search.semantic.enabled=true",
        "app.search.semantic.initial-delay-ms=3600000"})
@AutoConfigureMockMvc
@ContextConfiguration(initializers = CommerceApiTest.TestDatabaseGuard.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class SemanticSearchApiTest {
    @Autowired
    MockMvc mvc;

    @Autowired
    BookRepository books;

    @Autowired
    CategoryRepository categories;

    @MockitoBean
    BookSearchIndex index;

    @MockitoBean
    VectorStore store;

    Book first;
    Book second;

    @BeforeEach
    void seed() {
        books.deleteAll();
        var category = new Category();
        category.name = "Kỹ năng " + UUID.randomUUID();
        category.slug = UUID.randomUUID().toString();
        categories.save(category);
        first = save("Thói quen xanh", category, 100000, 5, "ACTIVE");
        second = save("Hành trình tập trung", category, 200000, 0, "ACTIVE");
        save("Sách ẩn", category, 50000, 5, "INACTIVE");
        when(index.check(any())).thenReturn(new BookSearchIndex.State("READY", 2));
        when(store.similaritySearch(any(org.springframework.ai.vectorstore.SearchRequest.class)))
                .thenReturn(results());
    }

    private List<Document> results() {
        return List.of(Document.builder().id(BookSearchIndex.documentId(first.id)).text("First").score(0.9).build(),
                Document.builder().id(BookSearchIndex.documentId(second.id)).text("Second").score(0.8).build());
    }

    private Book save(String title, Category category, int price, int stock, String status) {
        var book = new Book();
        book.title = title;
        book.category = category;
        book.price = BigDecimal.valueOf(price);
        book.originalPrice = book.price;
        book.stock = stock;
        book.status = status;
        book.description = "Hướng dẫn bớt trì hoãn.";
        book.coverUrl = "";
        book.rating = BigDecimal.ZERO;
        return books.save(book);
    }

    @Test
    @Order(1)
    void semanticResultsRespectPaginationPriceStockAndExplicitSorting() throws Exception {
        mvc.perform(get("/api/books").param("q", "tôi muốn bớt trì hoãn").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.search.mode").value("hybrid"))
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].id").value(first.id));
        mvc.perform(get("/api/books").param("q", "tôi muốn bớt trì hoãn").param("size", "1").param("page", "1"))
                .andExpect(jsonPath("$.items[0].id").value(second.id));
        mvc.perform(get("/api/books").param("q", "tôi muốn bớt trì hoãn")
                        .param("categoryId", first.category.id.toString()).param("maxPrice", "150000").param("inStock", "true"))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(first.id));
        mvc.perform(get("/api/books").param("q", "tôi muốn bớt trì hoãn").param("sort", "price_desc"))
                .andExpect(jsonPath("$.items[0].id").value(second.id));
        mvc.perform(get("/api/books").param("q", "x".repeat(501)))
                .andExpect(status().isBadRequest());
        clearInvocations(store);
        mvc.perform(get("/api/books").param("q", "bất kỳ").param("minPrice", "999999999"))
                .andExpect(jsonPath("$.totalItems").value(0))
                .andExpect(jsonPath("$.search.mode").value("keyword"))
                .andExpect(jsonPath("$.search.status").value("NO_CANDIDATES"));
        verifyNoInteractions(store);
    }

    @Test
    @Order(2)
    void reloadsStatusFromDatabaseAfterTheRemoteQueryFinishes() throws Exception {
        when(store.similaritySearch(any(org.springframework.ai.vectorstore.SearchRequest.class))).thenAnswer(call -> {
            first.status = "INACTIVE";
            books.save(first);
            return results();
        });
        mvc.perform(get("/api/books").param("q", "tập thói quen hàng ngày"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.search.mode").value("hybrid"))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(second.id));
    }

    @Test
    @Order(3)
    void unavailableProviderUsesSqlKeywordSearchWithoutFailingCatalog() throws Exception {
        when(store.similaritySearch(any(org.springframework.ai.vectorstore.SearchRequest.class)))
                .thenThrow(new IllegalStateException("Ollama stopped"));
        mvc.perform(get("/api/books").param("q", "Thói quen"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.search.mode").value("keyword"))
                .andExpect(jsonPath("$.search.status").value("UNAVAILABLE"))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(first.id));
        mvc.perform(get("/api/books"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.search.status").value("EMPTY_QUERY"));
    }

    @Test
    @Order(4)
    void readsFreshPriceAndStockAfterModelReturnsAndReportsIndexReadiness() throws Exception {
        when(store.similaritySearch(any(org.springframework.ai.vectorstore.SearchRequest.class))).thenAnswer(call -> {
            first.stock = 0;
            first = books.save(first);
            second.price = BigDecimal.valueOf(500000);
            second = books.save(second);
            return results();
        });
        mvc.perform(get("/api/books").param("q", "sống tập trung").param("inStock", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get("/api/books").param("q", "sống tập trung").param("maxPrice", "300000"))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(first.id));
        when(index.check(any())).thenReturn(new BookSearchIndex.State("INDEXING", 0));
        mvc.perform(get("/api/books").param("q", "Thói quen"))
                .andExpect(jsonPath("$.search.status").value("INDEXING"))
                .andExpect(jsonPath("$.search.mode").value("keyword"));
    }

    @Test
    @Order(5)
    void shortQueriesDoNotGetCategoryAliasesAndOrdinaryKeywordFallbackStillWorks() throws Exception {
        var category = new Category();
        category.name = "Kinh Doanh & Khởi Nghiệp";
        category.slug = UUID.randomUUID().toString();
        categories.save(category);
        var economics = save("Tư Bản Thế Kỷ 21", category, 100000, 5, "ACTIVE");
        save("Tâm Lý Học Về Tiền", category, 200000, 0, "ACTIVE");
        save("Sách kinh tế đã ẩn", category, 50000, 10, "INACTIVE");
        when(store.similaritySearch(any(org.springframework.ai.vectorstore.SearchRequest.class))).thenReturn(List.of());
        mvc.perform(get("/api/books").param("q", "kinh tế").param("size", "1"))
                .andExpect(jsonPath("$.search.mode").value("hybrid"))
                .andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get("/api/books").param("q", "kinh te").param("size", "1").param("page", "1"))
                .andExpect(jsonPath("$.totalItems").value(0));
        when(store.similaritySearch(any(org.springframework.ai.vectorstore.SearchRequest.class)))
                .thenThrow(new IllegalStateException("Ollama stopped"));
        mvc.perform(get("/api/books").param("q", "sách về kinh tế").param("inStock", "true")
                        .param("maxPrice", "150000"))
                .andExpect(jsonPath("$.search.mode").value("keyword"))
                .andExpect(jsonPath("$.search.status").value("UNAVAILABLE"))
                .andExpect(jsonPath("$.totalItems").value(0));
        mvc.perform(get("/api/books").param("q", "Tư Bản").param("inStock", "true")
                        .param("maxPrice", "150000"))
                .andExpect(jsonPath("$.search.mode").value("keyword"))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(economics.id));
        mvc.perform(get("/api/books").param("q", "kinh tế").param("categoryId", first.category.id.toString()))
                .andExpect(jsonPath("$.totalItems").value(0));
    }
}
