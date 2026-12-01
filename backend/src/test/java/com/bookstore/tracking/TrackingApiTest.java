package com.bookstore.tracking;

import com.bookstore.entity.Account;
import com.bookstore.entity.Book;
import com.bookstore.repository.AccountRepository;
import com.bookstore.repository.BookRepository;
import com.bookstore.exception.BusinessException;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

@SpringBootTest(properties = {
        "spring.config.import=", "spring.datasource.url=jdbc:h2:mem:tracking_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.datasource.hikari.connection-init-sql=SET TIME ZONE 'UTC'",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=", "ADMIN_PASSWORD=", "app.search.semantic.enabled=false", "app.tracking.enabled=true"
})
@AutoConfigureMockMvc
class TrackingApiTest {
    @Autowired
    MockMvc mvc;

    @Autowired
    ActivityEventRepository events;

    @Autowired
    BookRepository books;

    @Autowired
    AccountRepository accounts;

    @Autowired
    TrackingService tracking;

    int bookId;
    long accountId;

    @BeforeEach
    void seed() {
        events.deleteAll();
        accounts.deleteAll();
        var account = new Account();
        account.setFullName("Tracking customer");
        account.setEmail("tracking-" + UUID.randomUUID() + "@example.test");
        account.setPhone("0901234567");
        account.setRole("CUSTOMER");
        account.setStatus("ACTIVE");
        account.setPasswordHash("!disabled");
        accountId = accounts.saveAndFlush(account).getId();

        var book = new Book();
        book.setTitle("Tracking fixture");
        book.setStatus("ACTIVE");
        book.setPrice(BigDecimal.TEN);
        book.setOriginalPrice(BigDecimal.TEN);
        book.setStock(5);
        bookId = books.save(book).getId();
    }

    RequestPostProcessor role(String role) {
        return authentication(new UsernamePasswordAuthenticationToken(accountId, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    String view(String eventId) {
        return "{\"eventId\":\"" + eventId + "\",\"eventType\":\"BOOK_VIEW\",\"bookId\":" + bookId +
                ",\"accountId\":999}";
    }

    @Test
    void visitorCookieIsHttpOnlyAndDoesNotCreateSession() throws Exception {
        var result = mvc.perform(post("/api/tracking/visitor").header("X-Requested-With", "XMLHttpRequest"))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("HttpOnly"))).andReturn();
        assertNull(result.getRequest().getSession(false));
        var cookie = result.getResponse().getCookie("visitor_id");
        assertNotNull(cookie);
        mvc.perform(post("/api/tracking/visitor").cookie(cookie).header("X-Requested-With", "XMLHttpRequest"))
                .andExpect(status().isNoContent()).andExpect(header().doesNotExist("Set-Cookie"));
    }

    @Test
    void duplicateEventAndForgedIdentityAndServerEvents() throws Exception {
        String id = UUID.randomUUID().toString();
        Cookie cookie = new Cookie("visitor_id", UUID.randomUUID().toString());
        for (int i = 0; i < 2; i++)
            mvc.perform(post("/api/tracking/events").cookie(cookie).header("X-Requested-With", "XMLHttpRequest")
                    .contentType("application/json").content(view(id))).andExpect(status().isNoContent());
        assertEquals(1, events.count());
        assertNull(events.findAll().getFirst().getAccountId());
        mvc.perform(post("/api/tracking/events").with(role("CUSTOMER")).cookie(cookie)
                        .header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json").content(view(UUID.randomUUID().toString())))
                .andExpect(status().isNoContent());
        assertTrue(events.findAll().stream().anyMatch(e -> Long.valueOf(accountId).equals(e.getAccountId())));
        for (String type : List.of("ORDER_CREATED", "CART_ADD", "CHAT_MESSAGE"))
            mvc.perform(post("/api/tracking/events").header("X-Requested-With", "XMLHttpRequest")
                            .contentType("application/json")
                            .content("{\"eventId\":\"" + UUID.randomUUID() + "\",\"eventType\":\"" + type + "\"}"))
                    .andExpect(status().isBadRequest());
        mvc.perform(post("/api/tracking/events").contentType("application/json").content(view(id)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/tracking/events").header("X-Requested-With", "XMLHttpRequest")
                .contentType("application/json")
                .content(view("invalid"))).andExpect(status().isBadRequest());
    }

    ActivityEvent event(ActivityEventType type, String visitor, String timestamp) {
        var e = new ActivityEvent();
        e.setEventId(UUID.randomUUID().toString());
        e.setEventType(type);
        e.setVisitorId(visitor);
        e.setCreatedAt(Instant.parse(timestamp));
        e.setBookId(type == ActivityEventType.BOOK_VIEW ? bookId : null);
        if (type == ActivityEventType.SEARCH_SUBMITTED) {
            e.setQuery("quản lý tiền");
            e.setSearchMode("keyword");
        }
        return e;
    }

    @Test
    void searchSubmissionWithoutModeAndLegacyPayloadsAreRecordedAsHybrid() throws Exception {
        for (String legacy : List.of("", ",\"searchMode\":\"keyword\"", ",\"searchMode\":\"semantic\"", ",\"searchMode\":\"hybrid\"")) {
            mvc.perform(post("/api/tracking/events").header("X-Requested-With", "XMLHttpRequest")
                            .contentType("application/json").content("{\"eventId\":\"" + UUID.randomUUID()
                                    + "\",\"eventType\":\"SEARCH_SUBMITTED\",\"query\":\"  học lập trình  \",\"source\":\"SEARCH\"" + legacy + "}"))
                    .andExpect(status().isNoContent());
        }
        assertEquals(4, events.count());
        assertTrue(events.findAll().stream().allMatch(e -> "hybrid".equals(e.getSearchMode()) && "học lập trình".equals(e.getQuery())));
    }

    @Test
    void hybridSearchTrackingStillRejectsMalformedEvents() throws Exception {
        for (String extra : List.of(",\"query\":\" \"", ",\"query\":\"Java\",\"searchMode\":\"unknown\"",
                ",\"query\":\"Java\",\"bookId\":1", ",\"query\":\"Java\",\"source\":\"ADMIN\"")) {
            mvc.perform(post("/api/tracking/events").header("X-Requested-With", "XMLHttpRequest")
                            .contentType("application/json").content("{\"eventId\":\"" + UUID.randomUUID()
                                    + "\",\"eventType\":\"SEARCH_SUBMITTED\"" + extra + "}"))
                    .andExpect(status().isBadRequest());
        }
        assertEquals(0, events.count());
    }

    @Test
    void analyticsPreservesHistoricalModesAndIncludesHybrid() throws Exception {
        String visitor = UUID.randomUUID().toString();
        for (String mode : List.of("keyword", "semantic", "hybrid")) {
            var search = event(ActivityEventType.SEARCH_SUBMITTED, visitor, "2026-11-12T04:00:00Z");
            search.setSearchMode(mode);
            events.saveAndFlush(search);
        }
        mvc.perform(get("/api/admin/analytics?from=2026-11-12&to=2026-11-12").with(role("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.summary.searches").value(3))
                .andExpect(jsonPath("$.topQueries.length()").value(3))
                .andExpect(jsonPath("$.topQueries[?(@.searchMode == 'hybrid')].total").value(1))
                .andExpect(jsonPath("$.topQueries[?(@.searchMode == 'keyword')].total").value(1))
                .andExpect(jsonPath("$.topQueries[?(@.searchMode == 'semantic')].total").value(1));
    }

    @Test
    void aggregatesUseLocalDateBoundariesFillZerosAndEnforceRoles() throws Exception {
        var a = UUID.randomUUID().toString();
        var b = UUID.randomUUID().toString();
        events.saveAllAndFlush(List.of(
                event(ActivityEventType.BOOK_VIEW, a, "2026-11-11T17:00:00Z"),
                event(ActivityEventType.BOOK_VIEW, a, "2026-11-12T03:00:00Z"),
                event(ActivityEventType.SEARCH_SUBMITTED, a, "2026-11-12T04:00:00Z"),
                event(ActivityEventType.BOOK_VIEW, b, "2026-11-12T16:59:59.999999Z"),
                event(ActivityEventType.CART_ADD, b, "2026-11-12T05:00:00Z"),
                event(ActivityEventType.BOOK_VIEW, b, "2026-11-12T17:00:00Z")));
        String url = "/api/admin/analytics?from=2026-11-12&to=2026-11-12";
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        mvc.perform(get(url).with(role("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(get(url).with(role("ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.activeVisitors").value(2))
                .andExpect(jsonPath("$.summary.bookViews").value(3))
                .andExpect(jsonPath("$.summary.searches").value(1))
                .andExpect(jsonPath("$.summary.cartAdds").value(1))
                .andExpect(jsonPath("$.daily[0].bookViews").value(3))
                .andExpect(jsonPath("$.topBooks[0].views").value(3))
                .andExpect(jsonPath("$.topQueries[0].query").value("quản lý tiền"));
        mvc.perform(get("/api/admin/analytics?from=2026-11-10&to=2026-11-12").with(role("ADMIN")))
                .andExpect(jsonPath("$.daily[0].bookViews").value(0)).andExpect(jsonPath("$.daily.length()").value(3));
        mvc.perform(get("/api/admin/analytics?from=2026-11-13&to=2026-11-12").with(role("ADMIN")))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/analytics?from=2026-01-01&to=2026-11-12").with(role("ADMIN")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void cartAddSuccessOnlyAndOrderIdDeduplicates() throws Exception {
        mvc.perform(post("/api/cart/guest/items").header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json").content("{\"items\":[],\"bookId\":" + bookId + ",\"quantity\":1}"))
                .andExpect(status().isOk());
        assertEquals(1, events.count());
        mvc.perform(post("/api/cart/guest/items").header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json").content("{\"items\":[],\"bookId\":" + bookId + ",\"quantity\":999}"))
                .andExpect(status().is4xxClientError());
        assertEquals(1, events.count());
        var context = new TrackingDtos.Context(UUID.randomUUID().toString(), accountId);
        tracking.recordServer(ActivityEventType.ORDER_CREATED, context, null, 123L);
        tracking.recordServer(ActivityEventType.ORDER_CREATED, context, null, 123L);
        assertEquals(2, events.count());
    }

    @Test
    void quotaAndRetention() {
        String visitor = UUID.randomUUID().toString();
        for (int i = 0; i < 120; i++)
            tracking.quota(visitor, "test-" + visitor);
        assertEquals(429,
                assertThrows(BusinessException.class, () -> tracking.quota(visitor, "test-" + visitor)).status);
        var old = event(ActivityEventType.BOOK_VIEW, visitor, Instant.now().minus(Duration.ofDays(91)).toString());
        events.saveAndFlush(old);
        tracking.cleanup();
        assertEquals(0, events.count());
    }

    @Test
    void recommendationRequiresChatSourceAndDeduplicates() throws Exception {
        String payload =
                "{\"eventId\":\"" + UUID.randomUUID() + "\",\"eventType\":\"RECOMMENDATION_CLICK\",\"bookId\":" +
                        bookId + ",\"source\":\"CHAT\"}";
        for (int i = 0; i < 2; i++)
            mvc.perform(post("/api/tracking/events")
                            .header("X-Requested-With", "XMLHttpRequest").contentType("application/json").content(payload))
                    .andExpect(status().isNoContent());
        assertEquals(1, events.count());
        assertEquals("CHAT", events.findAll().getFirst().getSource());
        mvc.perform(post("/api/tracking/events").header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json").content(payload.replace("\"CHAT\"", "\"CATALOG\"")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void weightedScoreIncludesEveryActionWithoutChangingRawCounts() throws Exception {
        String visitor = UUID.randomUUID().toString();
        for (var type : ActivityEventType.values())
            events.saveAndFlush(event(type, visitor, "2026-11-12T05:00:00Z"));
        // A second order contributes 10; an event outside the range contributes nothing.
        events.saveAndFlush(event(ActivityEventType.ORDER_CREATED, visitor, "2026-11-12T06:00:00Z"));
        events.saveAndFlush(event(ActivityEventType.ORDER_CREATED, visitor, "2026-11-12T17:00:00Z"));
        mvc.perform(get("/api/admin/analytics?from=2026-11-12&to=2026-11-12").with(role("ADMIN")))
                .andExpect(jsonPath("$.summary.ordersCreated").value(2))
                .andExpect(jsonPath("$.summary.chatMessages").value(1))
                .andExpect(jsonPath("$.summary.recommendationClicks").value(1))
                .andExpect(jsonPath("$.engagement.policyVersion").value("v1"))
                .andExpect(jsonPath("$.engagement.totalScore").value(32))
                .andExpect(jsonPath("$.engagement.actions[?(@.eventType == 'ORDER_CREATED')].weight").value(10))
                .andExpect(jsonPath("$.engagement.actions[?(@.eventType == 'ORDER_CREATED')].score").value(20));
        mvc.perform(get("/api/admin/analytics?from=2026-10-01&to=2026-10-01").with(role("ADMIN")))
                .andExpect(jsonPath("$.engagement.totalScore").value(0));
    }
}
