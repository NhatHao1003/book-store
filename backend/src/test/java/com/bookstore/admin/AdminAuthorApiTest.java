package com.bookstore.admin;

import com.bookstore.CommerceApiTest;
import com.bookstore.entity.Author;
import com.bookstore.entity.Category;
import com.bookstore.repository.AuthorRepository;
import com.bookstore.repository.CategoryRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.config.import=",
        "spring.datasource.url=jdbc:h2:mem:admin_author_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=", "ADMIN_PASSWORD=", "app.search.semantic.enabled=false", "app.ai.chat.enabled=false"})
@AutoConfigureMockMvc
@ContextConfiguration(initializers = CommerceApiTest.TestDatabaseGuard.class)
class AdminAuthorApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired AuthorRepository authors;
    @Autowired CategoryRepository categories;

    JsonNode create(String name) throws Exception {
        String response = mvc.perform(post("/api/admin/authors").with(user("admin").roles("ADMIN"))
                        .header("X-Requested-With", "XMLHttpRequest").contentType("application/json")
                        .content(json.writeValueAsString(Map.of("name", name))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(response);
    }

    @Test void returnsExistingAuthorDespiteCaseWhitespaceAndUnicodeDifferences() throws Exception {
        String suffix = UUID.randomUUID().toString();
        var old = new Author();
        old.setName("Nguyễn Nhật Ánh " + suffix);
        authors.saveAndFlush(old);
        var result = create("\u00a0  NGUYE\u0302\u0303N   NHẬT ÁNH " + suffix + " \t");
        assertEquals(old.getId(), result.get("id").asInt());
        assertEquals(old.getName(), result.get("name").asText());
    }

    @Test void newAuthorAppearsInOptionsAndCanBeSelectedWhenSavingBook() throws Exception {
        String name = "Tác giả mới " + UUID.randomUUID();
        var result = create("  " + name + "  ");
        int id = result.get("id").asInt();
        assertEquals(name, result.get("name").asText());
        assertEquals(id, create(name.toUpperCase(java.util.Locale.ROOT)).get("id").asInt());
        mvc.perform(get("/api/admin/catalog-options").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.authors[*].id", hasItem(id)));

        var category = new Category();
        category.setName("Thể loại " + UUID.randomUUID());
        category.setSlug(UUID.randomUUID().toString());
        categories.saveAndFlush(category);
        var body = Map.of("title", "Sách của tác giả mới", "categoryId", category.getId(), "authorId", id,
                "price", 100000, "originalPrice", 150000, "stock", 3,
                "coverUrl", "https://example.test/cover.jpg", "bestseller", false,
                "newRelease", true, "status", "ACTIVE");
        mvc.perform(post("/api/admin/books").with(user("admin").roles("ADMIN"))
                        .header("X-Requested-With", "XMLHttpRequest").contentType("application/json")
                        .content(json.writeValueAsString(body)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.authorId").value(id))
                .andExpect(jsonPath("$.author").value(name));
    }

    @Test void requiresAdminAndRejectsBlankOrOversizedNames() throws Exception {
        mvc.perform(post("/api/admin/authors").header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json").content("{\"name\":\"Test\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/admin/authors").with(user("customer").roles("CUSTOMER"))
                        .header("X-Requested-With", "XMLHttpRequest").contentType("application/json")
                        .content("{\"name\":\"Test\"}"))
                .andExpect(status().isForbidden());
        for (String name : List.of("  \t", "\u00a0  ", "a".repeat(256))) {
            mvc.perform(post("/api/admin/authors").with(user("admin").roles("ADMIN"))
                            .header("X-Requested-With", "XMLHttpRequest").contentType("application/json")
                            .content(json.writeValueAsString(Map.of("name", name))))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test void simultaneousRequestsReuseOneAuthor() throws Exception {
        String name = "Concurrent Author " + UUID.randomUUID();
        var pool = Executors.newFixedThreadPool(4);
        var ready = new CountDownLatch(4);
        var start = new CountDownLatch(1);
        try {
            var futures = IntStream.range(0, 4).mapToObj(i -> pool.submit(() -> {
                ready.countDown();
                assertTrue(start.await(5, TimeUnit.SECONDS));
                return create(i % 2 == 0 ? name : "  " + name.toUpperCase(java.util.Locale.ROOT) + "  ")
                        .get("id").asInt();
            })).toList();
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();
            int id = futures.getFirst().get(20, TimeUnit.SECONDS);
            for (var future : futures) assertEquals(id, future.get(20, TimeUnit.SECONDS));
            assertEquals(1, authors.findAll().stream().filter(a -> a.getName().equalsIgnoreCase(name)).count());
        } finally {
            start.countDown();
            pool.shutdownNow();
        }
    }
}
