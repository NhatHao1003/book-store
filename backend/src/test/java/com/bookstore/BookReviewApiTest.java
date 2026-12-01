package com.bookstore;

import com.bookstore.dto.ReviewDtos;
import com.bookstore.entity.*;
import com.bookstore.entity.Order;
import com.bookstore.repository.*;
import com.bookstore.service.BookReviewService;
import com.bookstore.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.config.import=", "spring.datasource.url=jdbc:h2:mem:book_reviews_test;MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
    "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
    "ADMIN_EMAIL=", "ADMIN_PASSWORD=", "app.search.semantic.enabled=false", "app.ai.chat.enabled=false", "app.tracking.enabled=false"
})
@AutoConfigureMockMvc
@ContextConfiguration(initializers = CommerceApiTest.TestDatabaseGuard.class)
class BookReviewApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired BookRepository books;
    @Autowired AccountRepository accounts;
    @Autowired BookReviewRepository reviews;
    @Autowired OrderRepository orders;
    @Autowired BookReviewService service;
    @Autowired PlatformTransactionManager transactions;
    Book book;
    Account a, b, admin;
    @BeforeEach void seed() {
        book = new Book(); book.setTitle("Review fixture"); book.setStatus("ACTIVE");
        book.setOriginalPrice(BigDecimal.TEN); book.setPrice(BigDecimal.TEN); book.setStock(5); book.setRating(BigDecimal.ZERO);
        book = books.saveAndFlush(book);
        a = account("Độc giả A", "CUSTOMER"); b = account("Độc giả B", "CUSTOMER"); admin = account("Admin", "ADMIN");
    }
    Account account(String name, String role) {
        var a = new Account(); a.setFullName(name); a.setEmail(UUID.randomUUID() + "@example.test");
        a.setPhone("0901234567"); a.setRole(role); a.setStatus("ACTIVE"); a.setPasswordHash("!test"); return accounts.saveAndFlush(a);
    }
    RequestPostProcessor as(Account user) {
        return authentication(new UsernamePasswordAuthenticationToken(user.getId(), null, List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole()))));
    }
    String url() { return "/api/books/" + book.getId() + "/reviews"; }
    ReviewDtos.Mine create(Account user, int rating, String comment) {
        return service.create(book.getId(), user.getId(), new ReviewDtos.Create(BigDecimal.valueOf(rating), comment));
    }
    @Test void publicReadsButMineAndWritesRequireLoginAndCustomHeader() throws Exception {
        mvc.perform(get(url())).andExpect(status().isOk()).andExpect(jsonPath("$.summary.averageRating").isEmpty())
            .andExpect(jsonPath("$.summary.reviewCount").value(0)).andExpect(jsonPath("$.summary.starCounts.1").value(0));
        mvc.perform(get(url() + "/me")).andExpect(status().isUnauthorized());
        mvc.perform(post(url()).header("X-Requested-With", "XMLHttpRequest").contentType("application/json")
            .content("{\"rating\":5,\"comment\":\"Tốt\"}")).andExpect(status().isUnauthorized());
        mvc.perform(post(url()).with(as(a)).contentType("application/json").content("{\"rating\":5,\"comment\":\"Tốt\"}"))
            .andExpect(status().isForbidden());
        mvc.perform(get(url() + "/me").with(as(a))).andExpect(status().isNoContent());
    }
    @Test void loggedInNonBuyerCanCreateAndCannotForgeIdentityOrPurchase() throws Exception {
        mvc.perform(post(url()).with(as(a)).header("X-Requested-With", "XMLHttpRequest").contentType("application/json")
            .content("{\"rating\":4,\"comment\":\"  Nội dung rõ ràng.  \",\"accountId\":" + b.getId() + ",\"verifiedPurchase\":true}"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.verifiedPurchase").value(false))
            .andExpect(jsonPath("$.displayName").value(a.getFullName())).andExpect(jsonPath("$.comment").value("Nội dung rõ ràng."));
        assertTrue(reviews.findByBookIdAndAccountId(book.getId(), b.getId()).isEmpty());
        mvc.perform(post(url()).with(as(a)).header("X-Requested-With", "XMLHttpRequest").contentType("application/json")
            .content("{\"rating\":2,\"comment\":\"Lặp\"}")).andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("REVIEW_ALREADY_EXISTS"));
        mvc.perform(get(url())).andExpect(jsonPath("$.items[0].accountId").doesNotExist())
            .andExpect(jsonPath("$.items[0].email").doesNotExist()).andExpect(jsonPath("$.summary.averageRating").value(4));
        assertEquals(1, books.findById(book.getId()).orElseThrow().getReviewCount());
        assertEquals(0, new BigDecimal("4").compareTo(books.findById(book.getId()).orElseThrow().getRating()));
        // ADMIN is also a logged-in reader, so it may write a personal review.
        mvc.perform(post(url()).with(as(admin)).header("X-Requested-With", "XMLHttpRequest").contentType("application/json")
            .content("{\"rating\":3,\"comment\":\"Góc nhìn khác\"}")).andExpect(status().isCreated());
    }
    @Test void validationPaginationAndInactiveBooks() throws Exception {
        for (String rating : List.of("0", "6", "2.5", "null")) mvc.perform(post(url()).with(as(a))
            .header("X-Requested-With", "XMLHttpRequest").contentType("application/json")
            .content("{\"rating\":" + rating + ",\"comment\":\"Nội dung\"}")).andExpect(status().isBadRequest());
        for (String comment : List.of("   ", "a".repeat(2001))) mvc.perform(post(url()).with(as(a))
            .header("X-Requested-With", "XMLHttpRequest").contentType("application/json")
            .content(json.writeValueAsString(Map.of("rating", 5, "comment", comment)))).andExpect(status().isBadRequest());
        mvc.perform(get(url() + "?page=-1")).andExpect(status().isBadRequest());
        mvc.perform(get(url() + "?size=51")).andExpect(status().isBadRequest());
        book.setStatus("HIDDEN"); books.saveAndFlush(book);
        mvc.perform(get(url())).andExpect(status().isNotFound());
        mvc.perform(post(url()).with(as(a)).header("X-Requested-With", "XMLHttpRequest").contentType("application/json")
            .content("{\"rating\":5,\"comment\":\"Tốt\"}")).andExpect(status().isNotFound());
    }
    Order purchase(Long accountId, Integer bookId, String status) {
        var order = new Order(); order.setAccountId(accountId); order.setStatus(status); order.setCreatedAt(Instant.now());
        var item = new OrderItem(); item.setOrder(order); item.setBookId(bookId); item.setQuantity(1);
        item.setBookTitle("Fixture"); item.setLineTotal(BigDecimal.TEN); item.setUnitPrice(BigDecimal.TEN); order.getItems().add(item);
        return orders.saveAndFlush(order);
    }
    @Test void purchaseBadgeIsComputedFromDeliveredOrderForCorrectBookAndAccount() throws Exception {
        create(a, 5, "Viết trước khi mua");
        purchase(b.getId(), book.getId(), "DELIVERED"); purchase(null, book.getId(), "DELIVERED");
        var other = new Book(); other.setTitle("Other"); other.setStatus("ACTIVE"); other = books.saveAndFlush(other);
        purchase(a.getId(), other.getId(), "DELIVERED");
        var order = purchase(a.getId(), book.getId(), "PENDING");
        mvc.perform(get(url())).andExpect(jsonPath("$.items[0].verifiedPurchase").value(false));
        order.setStatus("DELIVERED"); orders.saveAndFlush(order);
        mvc.perform(get(url())).andExpect(jsonPath("$.items[0].verifiedPurchase").value(true));
        order.setStatus("CANCELLED"); orders.saveAndFlush(order);
        mvc.perform(get(url())).andExpect(jsonPath("$.items[0].verifiedPurchase").value(false));
    }
    @Test void editUsesVersionAndDeleteOnlyTouchesCurrentAccount() throws Exception {
        var review = create(a, 5, "Ban đầu");
        mvc.perform(put(url() + "/me").with(as(b)).header("X-Requested-With", "XMLHttpRequest").contentType("application/json")
            .content("{\"rating\":1,\"comment\":\"Không sở hữu\",\"version\":0}")).andExpect(status().isNotFound());
        mvc.perform(delete(url() + "/me").with(as(b)).header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isNotFound());
        mvc.perform(put(url() + "/me").with(as(a)).header("X-Requested-With", "XMLHttpRequest").contentType("application/json")
            .content("{\"rating\":2,\"comment\":\"Đã sửa\",\"version\":" + review.version() + "}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(review.version() + 1));
        mvc.perform(put(url() + "/me").with(as(a)).header("X-Requested-With", "XMLHttpRequest").contentType("application/json")
            .content("{\"rating\":1,\"comment\":\"Bản cũ\",\"version\":" + review.version() + "}"))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REVIEW_CONFLICT"));
        assertEquals(0, new BigDecimal("2").compareTo(books.findById(book.getId()).orElseThrow().getRating()));
        mvc.perform(delete(url() + "/me").with(as(a)).header("X-Requested-With", "XMLHttpRequest")).andExpect(status().isNoContent());
        assertEquals(0, books.findById(book.getId()).orElseThrow().getReviewCount());
        assertEquals(0, BigDecimal.ZERO.compareTo(books.findById(book.getId()).orElseThrow().getRating()));
    }
    @Test void moderationEnforcesAdminAndHiddenEditsStayHiddenAndDoNotAffectRating() throws Exception {
        var review = create(a, 5, "Nội dung thử"); create(b, 1, "Một góc nhìn khác");
        String moderationUrl = "/api/admin/reviews/" + review.id() + "/moderation";
        mvc.perform(get("/api/admin/reviews").with(as(a))).andExpect(status().isForbidden());
        mvc.perform(put(moderationUrl).with(as(a)).header("X-Requested-With", "XMLHttpRequest").contentType("application/json")
            .content("{\"status\":\"HIDDEN\",\"reason\":\"Vi phạm\",\"version\":0}")).andExpect(status().isForbidden());
        mvc.perform(put(moderationUrl).with(as(admin)).header("X-Requested-With", "XMLHttpRequest").contentType("application/json")
            .content("{\"status\":\"HIDDEN\",\"reason\":\"  \",\"version\":0}")).andExpect(status().isBadRequest());
        var hidden = service.moderate(review.id(), admin.getId(), new ReviewDtos.Moderation("HIDDEN", "Nội dung cần xem lại", review.version()));
        mvc.perform(get(url())).andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.summary.averageRating").value(1));
        var edited = service.update(book.getId(), a.getId(), new ReviewDtos.Update(BigDecimal.valueOf(4), "Nội dung đã sửa", hidden.version()));
        assertEquals("HIDDEN", edited.status());
        assertEquals(1, books.findById(book.getId()).orElseThrow().getReviewCount());
        service.moderate(review.id(), admin.getId(), new ReviewDtos.Moderation("VISIBLE", "Đã phù hợp", edited.version()));
        mvc.perform(get(url())).andExpect(jsonPath("$.summary.averageRating").value(2.5)).andExpect(jsonPath("$.summary.reviewCount").value(2));
        mvc.perform(get("/api/admin/reviews?status=VISIBLE").with(as(admin))).andExpect(status().isOk());
        var stored = reviews.findById(review.id()).orElseThrow(); assertEquals(admin.getId(), stored.getModeratedBy());
    }
    @Test void concurrentCreateForSameAccountCreatesOneReview() throws Exception {
        var pool = Executors.newFixedThreadPool(2); var start = new CountDownLatch(1);
        Callable<Integer> operation = () -> { start.await(); try { create(a, 4, "Cùng thao tác"); return 201; } catch (BusinessException e) { return e.status; } };
        try {
            var first = pool.submit(operation); var second = pool.submit(operation); start.countDown();
            assertEquals(Set.of(201, 409), Set.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)));
            assertEquals(1, books.findById(book.getId()).orElseThrow().getReviewCount());
        } finally { pool.shutdownNow(); }
    }
    @Test void concurrentDifferentReviewersKeepAggregateCorrect() throws Exception {
        var pool = Executors.newFixedThreadPool(2); var start = new CountDownLatch(1);
        try {
            var first = pool.submit(() -> { start.await(); return create(a, 5, "Rất hay"); });
            var second = pool.submit(() -> { start.await(); return create(b, 1, "Chưa phù hợp"); });
            start.countDown(); first.get(10, TimeUnit.SECONDS); second.get(10, TimeUnit.SECONDS);
            var stored = books.findById(book.getId()).orElseThrow(); assertEquals(2, stored.getReviewCount());
            assertEquals(0, BigDecimal.valueOf(3).compareTo(stored.getRating()));
        } finally { pool.shutdownNow(); }
    }
    @Test void rollbackRevertsReviewAndCachedAggregateTogether() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> { create(a, 5, "Sẽ rollback"); status.setRollbackOnly(); });
        assertTrue(reviews.findByBookIdAndAccountId(book.getId(), a.getId()).isEmpty());
        var stored = books.findById(book.getId()).orElseThrow(); assertEquals(0, stored.getReviewCount());
        assertEquals(0, BigDecimal.ZERO.compareTo(stored.getRating()));
    }
    @Test void paginationCountsAllVisibleReviewsAndHasStableOrdering() throws Exception {
        create(a, 5, "A"); create(b, 3, "B"); create(admin, 1, "Admin");
        mvc.perform(get(url() + "?page=1&size=2")).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].displayName").value(a.getFullName())).andExpect(jsonPath("$.totalElements").value(3))
            .andExpect(jsonPath("$.summary.reviewCount").value(3)).andExpect(jsonPath("$.summary.starCounts.5").value(1));
    }
}
