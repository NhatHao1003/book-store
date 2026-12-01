package com.bookstore.admin;

import com.bookstore.CommerceApiTest;
import com.bookstore.entity.*;
import com.bookstore.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.config.import=", "spring.datasource.url=jdbc:h2:mem:admin_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=", "ADMIN_PASSWORD=", "app.search.semantic.enabled=false", "app.ai.chat.enabled=false"})
@AutoConfigureMockMvc
@ContextConfiguration(initializers=CommerceApiTest.TestDatabaseGuard.class)
class AdminBookApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired CategoryRepository categories;
    @Autowired BookRepository books;
    int categoryId;

    @BeforeEach void seed() {
        var c=new Category(); c.setName("Admin "+UUID.randomUUID()); c.setSlug(UUID.randomUUID().toString());
        categoryId=categories.save(c).getId();
    }
    String body(long version, String status, int price) {
        return """
                {"title":"  Sách quản trị  ","categoryId":%d,"price":%d,"originalPrice":200000,
                "stock":5,"coverUrl":"https://example.test/book.jpg","description":"Nội dung sách",
                "bestseller":false,"newRelease":true,"status":"%s","version":%d}
                """.formatted(categoryId,price,status,version);
    }
    @Test void createsBookAndUpdatesWithVersionProtection() throws Exception {
        var response=mvc.perform(post("/api/admin/books").with(user("admin").roles("ADMIN"))
                .header("X-Requested-With","XMLHttpRequest").contentType("application/json").content(body(0,"ACTIVE",100000)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.title").value("Sách quản trị"))
                .andReturn().getResponse().getContentAsString();
        int id=json.readTree(response).get("id").asInt();
        long version=json.readTree(response).get("version").asLong();
        assertFalse(books.findById(id).orElseThrow().getSlug().isBlank());
        mvc.perform(put("/api/admin/books/"+id).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With","XMLHttpRequest").contentType("application/json").content(body(version,"INACTIVE",120000)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INACTIVE"));
        mvc.perform(get("/api/books/"+id)).andExpect(status().isNotFound());
        mvc.perform(put("/api/admin/books/"+id).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With","XMLHttpRequest").contentType("application/json").content(body(version,"ACTIVE",100000)))
                .andExpect(status().isConflict());
    }
    @Test void validatesInputAndRoles() throws Exception {
        mvc.perform(get("/api/admin/books")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/books").with(user("customer").roles("CUSTOMER"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/books").with(user("admin").roles("ADMIN"))
                .header("X-Requested-With","XMLHttpRequest").contentType("application/json").content(body(0,"ACTIVE",0)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/books?size=101").with(user("admin").roles("ADMIN"))).andExpect(status().isBadRequest());
    }
    @Test void rejectsMissingNullAndFractionalStockWithoutChangingInventory() throws Exception {
        var response=mvc.perform(post("/api/admin/books").with(user("admin").roles("ADMIN"))
                .header("X-Requested-With","XMLHttpRequest").contentType("application/json").content(body(0,"ACTIVE",100000)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        int id=json.readTree(response).get("id").asInt();
        for(String missing:java.util.List.of("stock","bestseller","newRelease")) {
            var payload=(com.fasterxml.jackson.databind.node.ObjectNode)json.readTree(body(0,"ACTIVE",100000));payload.remove(missing);
            mvc.perform(put("/api/admin/books/"+id).with(user("admin").roles("ADMIN"))
                    .header("X-Requested-With","XMLHttpRequest").contentType("application/json").content(payload.toString())).andExpect(status().isBadRequest());
        }
        for(String stock:java.util.List.of("null","2.9")) {
            var payload=(com.fasterxml.jackson.databind.node.ObjectNode)json.readTree(body(0,"ACTIVE",100000));payload.set("stock",json.readTree(stock));
            mvc.perform(put("/api/admin/books/"+id).with(user("admin").roles("ADMIN"))
                    .header("X-Requested-With","XMLHttpRequest").contentType("application/json").content(payload.toString())).andExpect(status().isBadRequest());
        }
        assertEquals(5,books.findById(id).orElseThrow().getStock());
    }
}
