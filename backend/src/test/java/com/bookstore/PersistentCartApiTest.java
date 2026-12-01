package com.bookstore;

import com.bookstore.entity.*;
import com.bookstore.repository.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.context.*;
import com.bookstore.service.CartService;

import java.util.concurrent.*;
import java.math.BigDecimal;
import java.util.*;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.config.import=", "spring.datasource.url=${CART_TEST_DB_URL:jdbc:h2:mem:persistent_cart_test;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.driver-class-name=${CART_TEST_DB_DRIVER:org.h2.Driver}", "spring.datasource.username=${CART_TEST_DB_USER:sa}", "spring.datasource.password=${CART_TEST_DB_PASSWORD:}",
        "spring.jpa.hibernate.ddl-auto=${CART_TEST_DDL:create-drop}", "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=", "ADMIN_PASSWORD=", "app.search.semantic.enabled=false", "app.tracking.enabled=true"})
@AutoConfigureMockMvc
@ContextConfiguration(initializers = PersistentCartApiTest.DatabaseGuard.class)
class PersistentCartApiTest {
    public static class DatabaseGuard implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        public void initialize(ConfigurableApplicationContext context) {
            String url = context.getEnvironment().getProperty("spring.datasource.url", "");
            if (!url.startsWith("jdbc:h2:mem:") &&
                    !url.matches("jdbc:mariadb://localhost:3306/ecobook_cart_(?:bootstrap_)?test_[0-9]+"))
                throw new IllegalStateException("Cart tests require an isolated test database");
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    AccountRepository accounts;

    @Autowired
    BookRepository books;

    @Autowired
    CategoryRepository categories;

    @Autowired
    CartService carts;

    long accountId;

    int bookId;

    @BeforeEach
    void seed() {
        var account = new Account();
        account.setFullName("Cart customer");
        account.setEmail(UUID.randomUUID() + "@example.test");
        account.setPhone("0912345678");
        account.setPasswordHash("!disabled");
        account.setRole("CUSTOMER");
        account.setStatus("ACTIVE");
        accountId = accounts.saveAndFlush(account).getId();
        var category = new Category();
        category.setName("Cart " + UUID.randomUUID());
        category.setSlug(UUID.randomUUID().toString());
        categories.save(category);
        var book = new Book();
        book.setTitle("Cart book");
        book.setSlug(UUID.randomUUID().toString());
        book.setCategory(category);
        book.setPrice(BigDecimal.TEN);
        book.setOriginalPrice(BigDecimal.TEN);
        book.setStock(5);
        book.setStatus("ACTIVE");
        book.setRating(BigDecimal.ZERO);
        book.setCoverUrl("");
        bookId = books.saveAndFlush(book).getId();
    }

    RequestPostProcessor customer(long id) {
        return authentication(new UsernamePasswordAuthenticationToken(id, null,
                List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER"))));
    }

    String item(int quantity) {
        return "{\"bookId\":" + bookId + ",\"quantity\":" + quantity + "}";
    }

    String merge(String key, int quantity) {
        return "{\"mergeKey\":\"" + key + "\",\"items\":[" + item(quantity) + "]}";
    }

    @Test
    void guestsPreviewAndAddWithoutServerCart() throws Exception {
        mvc.perform(post("/api/cart/guest/items").header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content("{\"items\":[],\"bookId\":" + bookId + ",\"quantity\":2}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.count").value(2));
        mvc.perform(post("/api/cart/guest/preview").header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content("{\"items\":[" + item(2) + "]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(30020));
        mvc.perform(get("/api/cart")).andExpect(status().isUnauthorized());
    }

    @Test
    void accountCartSurvivesFreshRequestsAndIsPrivate() throws Exception {
        mvc.perform(post("/api/cart/items").with(customer(accountId)).header("X-Requested-With", "XMLHttpRequest")
                .contentType("application/json").content(item(2))).andExpect(status().isOk());
        mvc.perform(get("/api/cart").with(customer(accountId))).andExpect(jsonPath("$.count").value(2));
        mvc.perform(get("/api/cart")).andExpect(status().isUnauthorized());
    }

    @Test
    void mergeRetryDoesNotAddTwiceOrReturnOldCart() throws Exception {
        String key = UUID.randomUUID().toString();
        mvc.perform(post("/api/cart/merge").with(customer(accountId)).header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json").content(merge(key, 2)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cart.count").value(2));
        mvc.perform(post("/api/cart/items").with(customer(accountId)).header("X-Requested-With", "XMLHttpRequest")
                .contentType("application/json").content(item(1))).andExpect(status().isOk());
        mvc.perform(post("/api/cart/merge").with(customer(accountId)).header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json").content(merge(key, 2)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cart.count").value(3));
        mvc.perform(post("/api/cart/merge").with(customer(accountId)).header("X-Requested-With", "XMLHttpRequest")
                .contentType("application/json").content(merge(key, 1))).andExpect(status().isConflict());
    }

    @Test
    void overflowSkipsOnlyThatBookAndKeepsAccountQuantity() throws Exception {
        mvc.perform(post("/api/cart/items").with(customer(accountId)).header("X-Requested-With", "XMLHttpRequest")
                .contentType("application/json").content(item(3))).andExpect(status().isOk());
        mvc.perform(post("/api/cart/merge").with(customer(accountId)).header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json").content(merge(UUID.randomUUID().toString(), 4)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cart.count").value(3))
                .andExpect(jsonPath("$.skippedItems[0].reason").value("INSUFFICIENT_STOCK"));
    }

    @Test
    void invalidGuestPayloadsAreRejected() throws Exception {
        mvc.perform(post("/api/cart/guest/preview").header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json").content("{\"items\":[" + item(1) + "," + item(1) + "]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/cart/guest/preview").header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json").content("{\"items\":[" + item(0) + "]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void overflowDoesNotBlockAnotherValidBook() throws Exception {
        var book = books.findById(bookId).orElseThrow();
        var second = new Book();
        second.setTitle("Other book");
        second.setSlug(UUID.randomUUID().toString());
        second.setCategory(book.getCategory());
        second.setPrice(BigDecimal.TEN);
        second.setOriginalPrice(BigDecimal.TEN);
        second.setStock(5);
        second.setStatus("ACTIVE");
        second.setRating(BigDecimal.ZERO);
        second.setCoverUrl("");
        books.saveAndFlush(second);
        carts.change(accountId, bookId, 3, true);
        String body =
                "{\"mergeKey\":\"" + UUID.randomUUID() + "\",\"items\":[" + item(4) + ",{\"bookId\":" + second.getId() +
                        ",\"quantity\":1}]}";
        mvc.perform(post("/api/cart/merge").with(customer(accountId)).header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json").content(body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.mergedBookCount").value(1)).andExpect(jsonPath("$.cart.count").value(4))
                .andExpect(jsonPath("$.skippedItems.length()").value(1));
    }

    @Test
    void concurrentAddsDoNotLoseQuantity() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            Callable<Void> add = () -> {
                start.await();
                carts.change(accountId, bookId, 1, true);
                return null;
            };
            var first = pool.submit(add);
            var second = pool.submit(add);
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
            Assertions.assertEquals(2, carts.get(accountId).count());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentMergeKeyCannotBeClaimedByTwoAccounts() throws Exception {
        var other = new Account();
        other.setFullName("Other");
        other.setEmail(UUID.randomUUID() + "@example.test");
        other.setPhone("0912345678");
        other.setPasswordHash("!disabled");
        other.setRole("CUSTOMER");
        other.setStatus("ACTIVE");
        long otherId = accounts.saveAndFlush(other).getId();
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        String body = merge(UUID.randomUUID().toString(), 1);
        try {
            var futures = new ArrayList<Future<Integer>>();
            for (long id : List.of(accountId, otherId))
                futures.add(pool.submit(() -> {
                    start.await();
                    return mvc.perform(
                                    post("/api/cart/merge").with(customer(id)).header("X-Requested-With", "XMLHttpRequest")
                                            .contentType("application/json").content(body)).andReturn().getResponse()
                            .getStatus();
                }));
            start.countDown();
            var statuses = new ArrayList<Integer>();
            for (var future : futures)
                statuses.add(future.get(15, TimeUnit.SECONDS));
            Collections.sort(statuses);
            Assertions.assertEquals(List.of(200, 409), statuses);
            Assertions.assertEquals(1, carts.get(accountId).count() + carts.get(otherId).count());
        } finally {
            pool.shutdownNow();
        }
    }
}
