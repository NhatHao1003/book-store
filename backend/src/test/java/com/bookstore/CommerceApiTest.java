package com.bookstore;

import com.bookstore.entity.*;
import com.bookstore.repository.*;
import com.bookstore.dto.ApiDtos.*;
import com.bookstore.service.OrderService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.config.import=", "spring.datasource.url=${TEST_DB_URL:jdbc:h2:mem:ecobook_test;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.driver-class-name=${TEST_DB_DRIVER:org.h2.Driver}",
        "spring.datasource.username=${TEST_DB_USER:sa}", "spring.datasource.password=${TEST_DB_PASSWORD:}",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=", "ADMIN_PASSWORD=", "app.search.semantic.enabled=false", "app.ai.chat.enabled=false",
        "app.payments.sepay.enabled=false", "app.tracking.enabled=true"})
@AutoConfigureMockMvc
@ContextConfiguration(initializers = CommerceApiTest.TestDatabaseGuard.class)
public class CommerceApiTest {
    public static class TestDatabaseGuard implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        public void initialize(ConfigurableApplicationContext context) {
            var url = context.getEnvironment().getProperty("spring.datasource.url", "");
            if (!url.startsWith("jdbc:h2:mem:") && !url.matches("jdbc:mariadb://[^/]+/ecobook_test(?:\\?.*)?"))
                throw new IllegalStateException("Tests may only use in-memory H2 or dedicated ecobook_test MariaDB");
        }
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    BookRepository books;

    @Autowired
    CategoryRepository categories;

    @Autowired
    AccountRepository accounts;

    @Autowired
    OrderRepository orders;

    @Autowired
    OrderService orderService;

    @Autowired
    com.bookstore.tracking.ActivityEventRepository activityEvents;

    @Autowired
    com.bookstore.service.CartService cartService;

    @Autowired
    PasswordEncoder passwords;

    Integer bookId;

    @BeforeEach
    void seed() {
        var category = new Category();
        category.setName("Test " + UUID.randomUUID());
        category.setSlug(UUID.randomUUID().toString());
        categories.save(category);
        var book = new Book();
        book.setTitle("Test Book");
        book.setCategory(category);
        book.setPrice(new BigDecimal("150000"));
        book.setOriginalPrice(new BigDecimal("200000"));
        book.setStock(1);
        book.setStatus("ACTIVE");
        book.setCoverUrl("");
        book.setRating(new BigDecimal("5"));
        books.save(book);
        bookId = book.getId();
    }

    String loginAsCustomer(String email, MockHttpSession session) throws Exception {
        var account = new Account();
        account.setFullName("Test User");
        account.setEmail(email);
        account.setPhone("0912345678");
        account.setPasswordHash(passwords.encode("TestPass123"));
        account.setRole("CUSTOMER");
        account.setStatus("ACTIVE");
        accounts.saveAndFlush(account);
        var response = mvc.perform(post("/api/auth/login").session(session)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content(json.writeValueAsString(new LoginRequest(email, "TestPass123"))))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(response.getResponse().getContentAsString()).get("token").asText();
    }

    @Test
    void cartSurvivesLoginAndOrderIsAtomicAndIdempotent() throws Exception {
        var s = new MockHttpSession();
        String token = loginAsCustomer(UUID.randomUUID() + "@example.test", s);
        mvc.perform(post("/api/cart/merge").header("Authorization", "Bearer " + token)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json").content(
                                "{\"mergeKey\":\"" + UUID.randomUUID() + "\",\"items\":[{\"bookId\":" + bookId +
                                        ",\"quantity\":1}]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cart.count").value(1));
        mvc.perform(get("/api/cart").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.count").value(1));
        String key = UUID.randomUUID().toString();
        String body = json.writeValueAsString(
                new CheckoutRequest("Test User", "0912345678", "test@example.test", "123 Test Street, Test City", "",
                        "COD", null));
        long before = orders.count();
        long trackedOrdersBefore = activityEvents.findAll().stream()
                .filter(e -> e.getEventType() == com.bookstore.tracking.ActivityEventType.ORDER_CREATED).count();
        for (int i = 0; i < 2; i++)
            mvc.perform(post("/api/orders").session(s).header("Authorization", "Bearer " + token)
                            .header("Idempotency-Key", key).header("X-Requested-With", "XMLHttpRequest")
                            .contentType("application/json").content(body)).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.total").value(180000)).andExpect(jsonPath("$.status").value("PENDING"));
        assertEquals(before + 1, orders.count());
        assertEquals(trackedOrdersBefore + 1, activityEvents.findAll().stream()
                .filter(e -> e.getEventType() == com.bookstore.tracking.ActivityEventType.ORDER_CREATED).count());
        assertEquals(0, books.findById(bookId).orElseThrow().getStock());
        mvc.perform(get("/api/cart").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.count").value(0));
        var replenished = books.findById(bookId).orElseThrow();
        replenished.setStock(2);
        books.saveAndFlush(replenished);
        mvc.perform(post("/api/cart/items").header("Authorization", "Bearer " + token)
                .header("X-Requested-With", "XMLHttpRequest").contentType("application/json")
                .content("{\"bookId\":" + bookId + ",\"quantity\":1}")).andExpect(status().isOk());
        mvc.perform(post("/api/orders").header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", key).header("X-Requested-With", "XMLHttpRequest")
                .contentType("application/json").content(body)).andExpect(status().isCreated());
        mvc.perform(get("/api/cart").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.count").value(1));
        assertEquals(2, books.findById(bookId).orElseThrow().getStock());
        var owner = accounts.findAll().stream().filter(a -> a.getEmail().endsWith("@example.test")).findFirst()
                .orElseThrow();
    }

    @Test
    void stockFailureKeepsCartAndRollback() throws Exception {
        long eventsBefore = activityEvents.count();
        var s = new MockHttpSession();
        String token = loginAsCustomer(UUID.randomUUID() + "@example.test", s);
        var available = books.findById(bookId).orElseThrow();
        available.setStock(2);
        books.saveAndFlush(available);
        mvc.perform(post("/api/cart/items").header("Authorization", "Bearer " + token)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json").content("{\"bookId\":" + bookId + ",\"quantity\":2}"))
                .andExpect(status().isOk());
        available = books.findById(bookId).orElseThrow();
        available.setStock(1);
        books.saveAndFlush(available);
        eventsBefore = activityEvents.count();
        long before = orders.count();
        mvc.perform(post("/api/orders").session(s).header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", UUID.randomUUID().toString()).header("X-Requested-With", "XMLHttpRequest")
                .contentType("application/json").content(json.writeValueAsString(
                        new CheckoutRequest("Test User", "0912345678", "test@example.test",
                                "123 Test Street, Test City", "", "COD", null)))).andExpect(status().isConflict());
        assertEquals(before, orders.count());
        assertEquals(eventsBefore, activityEvents.count());
        assertEquals(1, books.findById(bookId).orElseThrow().getStock());
        mvc.perform(get("/api/cart").header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.count").value(2));
    }

    @Test
    void rolesBlockedStatusAndLogoutAreEnforced() throws Exception {
        mvc.perform(post("/api/orders").header("X-Requested-With", "XMLHttpRequest"))
                .andExpect(status().isUnauthorized());
        var s = new MockHttpSession();
        String email = UUID.randomUUID() + "@example.test";
        String token = loginAsCustomer(email, s);
        mvc.perform(get("/api/admin/books").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        var account = accounts.findByEmail(email).orElseThrow();
        account.setRole("ADMIN");
        accounts.save(account);
        mvc.perform(post("/api/orders").header("X-Requested-With", "XMLHttpRequest")
                .header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        account.setStatus("BLOCKED");
        accounts.save(account);
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        account.setStatus("ACTIVE");
        account.setRole("CUSTOMER");
        accounts.save(account);
        mvc.perform(post("/api/auth/logout").session(s).header("X-Requested-With", "XMLHttpRequest")
                .header("Authorization", "Bearer " + token)).andExpect(status().isNoContent());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void concurrentBuyersCannotOversell() throws Exception {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            String email = UUID.randomUUID() + "@example.test";
            loginAsCustomer(email, new MockHttpSession());
            long id = accounts.findByEmail(email).orElseThrow().getId();
            ids.add(id);
            cartService.change(id, bookId, 1, true);
        }
        var barrier = new CyclicBarrier(2);
        var executor = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Boolean>> tasks = ids.stream().<Callable<Boolean>>map(id -> () -> {
                barrier.await(10, TimeUnit.SECONDS);
                try {
                    orderService.place(id, UUID.randomUUID().toString(),
                            new CheckoutRequest("Test User", "0912345678", "test@example.test",
                                    "123 Test Street, Test City", "", "COD", null));
                    return true;
                } catch (com.bookstore.exception.BusinessException e) {
                    assertEquals("INSUFFICIENT_STOCK", e.code);
                    return false;
                }
            }).toList();
            int success = 0;
            for (var f : executor.invokeAll(tasks))
                if (f.get())
                    success++;
            assertEquals(1, success);
            assertEquals(0, books.findById(bookId).orElseThrow().getStock());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void userProfileManagementAndOrderHistoryAndCancel() throws Exception {
        var s = new MockHttpSession();
        String email = UUID.randomUUID() + "@example.test";
        String token = loginAsCustomer(email, s);

        // 1. Update Profile
        mvc.perform(put("/api/auth/profile").header("Authorization", "Bearer " + token)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content(json.writeValueAsString(new UpdateProfileRequest("Nguyen Van A", "0987654321", "123 Tran Hung Dao"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Nguyen Van A"))
                .andExpect(jsonPath("$.phone").value("0987654321"))
                .andExpect(jsonPath("$.address").value("123 Tran Hung Dao"));

        // 2. Change Password
        var pwdRes = mvc.perform(put("/api/auth/password").header("Authorization", "Bearer " + token)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content(json.writeValueAsString(new ChangePasswordRequest("TestPass123", "NewSecret456", "NewSecret456"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isString())
                .andReturn();
        String newToken = json.readTree(pwdRes.getResponse().getContentAsString()).get("token").asText();

        // Old token invalidated
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());

        // New token works
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + newToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Nguyen Van A"));

        // 3. Place order & check order list / detail
        mvc.perform(post("/api/cart/items").header("Authorization", "Bearer " + newToken)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json").content("{\"bookId\":" + bookId + ",\"quantity\":1}"))
                .andExpect(status().isOk());

        String key = UUID.randomUUID().toString();
        var orderRes = mvc.perform(post("/api/orders").session(s).header("Authorization", "Bearer " + newToken)
                        .header("Idempotency-Key", key).header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content(json.writeValueAsString(new CheckoutRequest("Nguyen Van A", "0987654321", email, "123 Tran Hung Dao", "Giao gio hanh chinh", "COD", null))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.receiverPhone").value("0987654321"))
                .andExpect(jsonPath("$.shippingAddress").value("123 Tran Hung Dao"))
                .andReturn();
        long orderId = json.readTree(orderRes.getResponse().getContentAsString()).get("id").asLong();

        // 4. List orders
        mvc.perform(get("/api/orders").header("Authorization", "Bearer " + newToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].id").value(orderId))
                .andExpect(jsonPath("$[0].status").value("PENDING"));

        // 5. Cancel order
        mvc.perform(post("/api/orders/" + orderId + "/cancel").header("Authorization", "Bearer " + newToken)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json").content("{\"reason\":\"Dat nham sach\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertEquals(1, books.findById(bookId).orElseThrow().getStock());
    }
}
