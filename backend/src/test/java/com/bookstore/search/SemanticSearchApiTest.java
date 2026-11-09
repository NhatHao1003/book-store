package com.bookstore.search;

import com.bookstore.CommerceApiTest;
import com.bookstore.entity.Book;
import com.bookstore.entity.Category;
import com.bookstore.repository.BookRepository;
import com.bookstore.repository.CategoryRepository;
import org.junit.jupiter.api.*;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.UUID;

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
        "app.search.semantic.dimensions=128",
        "spring.ai.google.genai.embedding.api-key=fixture-key",
        "app.search.semantic.initial-delay-ms=3600000",
        "app.search.semantic.index-file=./target/semantic-test-index.json"})
@AutoConfigureMockMvc
@ContextConfiguration(initializers = CommerceApiTest.TestDatabaseGuard.class)
@Import(SemanticSearchApiTest.Models.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class SemanticSearchApiTest {
    @TestConfiguration(proxyBeanMethods = false)
    static class Models {
        @Bean
        @Primary
        BookSearchIndexTest.FakeModel fixtureModel() {
            return new BookSearchIndexTest.FakeModel();
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    BookRepository books;

    @Autowired
    CategoryRepository categories;

    @Autowired
    BookSearchIndex index;

    @Autowired
    BookSearchIndexTest.FakeModel model;

    Book first;
    Book second;

    @BeforeEach
    void seed() {
        model.fail = false;
        model.afterQuery = () -> {};
        books.deleteAll();
        var category = new Category();
        category.name = "Kỹ năng " + UUID.randomUUID();
        category.slug = UUID.randomUUID().toString();
        categories.save(category);
        first = save("Thói quen xanh", category, 100000, 5, "ACTIVE");
        second = save("Hành trình tập trung", category, 200000, 0, "ACTIVE");
        save("Sách ẩn", category, 50000, 5, "INACTIVE");
        index.refresh();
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
    }

    @Test
    @Order(2)
    void reloadsStatusFromDatabaseAfterTheRemoteQueryFinishes() throws Exception {
        model.afterQuery = () -> {
            first.status = "INACTIVE";
            books.save(first);
        };
        mvc.perform(get("/api/books").param("q", "tập thói quen hàng ngày"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.search.mode").value("hybrid"))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].id").value(second.id));
    }

    @Test
    @Order(3)
    void unavailableProviderUsesSqlKeywordSearchWithoutFailingCatalog() throws Exception {
        model.fail = true;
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
}
