package com.bookstore.recommendation;

import com.bookstore.CommerceApiTest;
import com.bookstore.entity.Author;
import com.bookstore.entity.Book;
import com.bookstore.entity.Category;
import com.bookstore.repository.AuthorRepository;
import com.bookstore.repository.BookRepository;
import com.bookstore.repository.CategoryRepository;
import com.bookstore.tracking.ActivityEvent;
import com.bookstore.tracking.ActivityEventRepository;
import com.bookstore.tracking.ActivityEventType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.config.import=", "spring.datasource.url=jdbc:h2:mem:recommendation_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=", "ADMIN_PASSWORD=", "app.search.semantic.enabled=false", "app.tracking.enabled=true"
})
@AutoConfigureMockMvc
@ContextConfiguration(initializers = CommerceApiTest.TestDatabaseGuard.class)
class RecommendationApiTest {
    @Autowired MockMvc mvc;
    @Autowired BookRepository books;
    @Autowired CategoryRepository categories;
    @Autowired AuthorRepository authors;
    @Autowired ActivityEventRepository events;

    private Category preferred;
    private Book candidate;
    private Long accountId;

    @BeforeEach
    void seed() {
        preferred = new Category();
        preferred.setName("Recommendation " + UUID.randomUUID());
        preferred.setSlug(UUID.randomUUID().toString());
        categories.save(preferred);
        var author = new Author();
        author.setName("Author " + UUID.randomUUID());
        authors.save(author);
        candidate = saveBook(preferred, author, "Candidate");
        accountId = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
    }

    private Book saveBook(Category category, Author author, String title) {
        var book = new Book();
        book.setTitle(title);
        book.setCategory(category);
        book.setAuthor(author);
        book.setPrice(BigDecimal.TEN);
        book.setOriginalPrice(BigDecimal.TEN);
        book.setStock(2);
        book.setRating(BigDecimal.valueOf(4));
        book.setCoverUrl("");
        book.setDescription("");
        book.setStatus("ACTIVE");
        return books.save(book);
    }

    private ActivityEvent event(Integer bookId, ActivityEventType type, Instant createdAt) {
        var event = new ActivityEvent();
        event.setEventId(UUID.randomUUID().toString());
        event.setEventType(type);
        event.setVisitorId(UUID.randomUUID().toString());
        event.setAccountId(accountId);
        event.setBookId(bookId);
        event.setCreatedAt(createdAt);
        return event;
    }

    private Category category(String label) {
        var category = new Category();
        category.setName(label + " " + UUID.randomUUID());
        category.setSlug(UUID.randomUUID().toString());
        return categories.save(category);
    }

    private Author author(String label) {
        var author = new Author();
        author.setName(label + " " + UUID.randomUUID());
        return authors.save(author);
    }

    @Test
    void groupsEventsAndUsesTheStrongestWeightWithinTheTimeRange() {
        Instant start = Instant.parse("2026-11-01T00:00:00Z");
        Instant end = Instant.parse("2026-12-01T00:00:00Z");
        events.saveAllAndFlush(List.of(
                event(candidate.getId(), ActivityEventType.BOOK_VIEW, start),
                event(candidate.getId(), ActivityEventType.CART_ADD, end.minusSeconds(1)),
                event(candidate.getId(), ActivityEventType.BOOK_VIEW, end)));

        var interests = events.recentBookInterests(accountId, start, end);

        assertEquals(1, interests.size());
        assertEquals(candidate.getId(), interests.getFirst().getBookId());
        assertEquals(3, interests.getFirst().getWeight());
    }

    @Test
    void endpointIsPublicPrivateAndValidatesPreferences() throws Exception {
        mvc.perform(get("/api/recommendations").param("accountId", accountId.toString()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", allOf(containsString("private"), containsString("no-store"))))
                .andExpect(jsonPath("$.mode").value("DISCOVERY"))
                .andExpect(jsonPath("$.items.length()").value(greaterThan(0)))
                .andExpect(jsonPath("$.accountId").doesNotExist())
                .andExpect(jsonPath("$.score").doesNotExist());

        mvc.perform(get("/api/recommendations").param("preferredCategoryIds", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PREFERENCES"));
        mvc.perform(get("/api/recommendations").param("preferredCategoryIds", "not-an-id"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void preferenceMatchingPersonalizesWithoutApplyingCatalogFilters() throws Exception {
        mvc.perform(get("/api/recommendations")
                        .param("preferredCategoryIds", preferred.getId().toString())
                        .param("q", "unmatched")
                        .param("minPrice", "999999")
                        .param("inStock", "false")
                        .param("page", "99"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("PERSONALIZED"))
                .andExpect(jsonPath("$.items[0].book.id").value(candidate.getId()))
                .andExpect(jsonPath("$.items[0].reason").value("Phù hợp với thể loại bạn yêu thích"));
    }

    @Test
    void ranksPreferencesAndDistinctBookInteractionsByTheSpecifiedWeights() throws Exception {
        var categoryA = category("A");
        var categoryB = category("B");
        var categoryC = category("C");
        var authorX = author("X");
        var authorY = author("Y");
        var authorZ = author("Z");

        var source1 = saveBook(categoryA, authorX, "Source 1");
        var source2 = saveBook(categoryA, authorY, "Source 2");
        var source3 = saveBook(categoryB, authorX, "Source 3");
        var book101 = saveBook(categoryA, authorX, "Book 101");
        var book102 = saveBook(categoryB, authorY, "Book 102");
        var book103 = saveBook(categoryC, authorX, "Book 103");
        saveBook(categoryC, authorZ, "Book 104");
        var book105 = saveBook(categoryB, authorZ, "Book 105");
        var book106 = saveBook(categoryA, authorY, "Book 106");
        Instant now = Instant.now();
        events.saveAllAndFlush(List.of(
                event(source1.getId(), ActivityEventType.BOOK_VIEW, now.minusSeconds(30)),
                event(source2.getId(), ActivityEventType.CART_ADD, now.minusSeconds(20)),
                event(source3.getId(), ActivityEventType.BOOK_VIEW, now.minusSeconds(10))));

        mvc.perform(get("/api/recommendations")
                        .with(authentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                                accountId, null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_CUSTOMER")))))
                        .param("preferredCategoryIds", categoryB.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("PERSONALIZED"))
                .andExpect(jsonPath("$.items[0].book.id").value(book102.getId()))
                .andExpect(jsonPath("$.items[1].book.id").value(book105.getId()))
                .andExpect(jsonPath("$.items[2].book.id").value(book106.getId()))
                .andExpect(jsonPath("$.items[3].book.id").value(book101.getId()))
                .andExpect(jsonPath("$.items[4].book.id").value(book103.getId()));
    }

    @Test
    void onlyTheAuthenticatedAccountsRecentEventsPersonalizeItsResults() throws Exception {
        var source = saveBook(preferred, candidate.getAuthor(), "Private source");
        events.saveAndFlush(event(source.getId(), ActivityEventType.BOOK_VIEW, Instant.now()));
        long otherAccountId = accountId == Long.MAX_VALUE ? accountId - 1 : accountId + 1;

        mvc.perform(get("/api/recommendations").with(authentication(
                        new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                                otherAccountId, null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_CUSTOMER"))))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("DISCOVERY"));
        mvc.perform(get("/api/recommendations").with(authentication(
                        new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                                accountId, null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_CUSTOMER"))))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("PERSONALIZED"))
                .andExpect(jsonPath("$.items[0].book.id").value(candidate.getId()))
                .andExpect(content().string(not(containsString("\"id\":" + source.getId() + ","))));
    }
}
