package com.bookstore.admin;

import com.bookstore.CommerceApiTest;
import com.bookstore.entity.*;
import com.bookstore.repository.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.config.import=", "spring.datasource.url=jdbc:h2:mem:categories;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=", "ADMIN_PASSWORD=", "app.search.semantic.enabled=false", "app.ai.chat.enabled=false",
        "app.payments.sepay.enabled=false", "app.payments.sepay.virtual-account="})
@AutoConfigureMockMvc
@ContextConfiguration(initializers=CommerceApiTest.TestDatabaseGuard.class)
class AdminCategoryApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired CategoryRepository categories;
    @Autowired BookRepository books;

    String body(String name,String slug) throws Exception { return json.writeValueAsString(Map.of("name",name,"slug",slug)); }
    int create(String name,String slug) throws Exception {
        var response=mvc.perform(post("/api/admin/categories").with(user("admin").roles("ADMIN"))
                .header("X-Requested-With","XMLHttpRequest").contentType("application/json").content(body(name,slug)))
                .andExpect(status().isCreated()).andReturn().getResponse();
        return json.readTree(response.getContentAsString()).get("id").asInt();
    }
    @Test void createsAndRenamesKeepingBookLink() throws Exception {
        String suffix=UUID.randomUUID().toString();
        int id=create("  Cinema "+suffix+"  ","  cinema-"+suffix+"  ");
        assertEquals("Cinema "+suffix,categories.findById(id).orElseThrow().getName());
        var book=new Book();book.setTitle("Film");book.setCategory(categories.findById(id).orElseThrow());
        book.setPrice(BigDecimal.TEN);book.setOriginalPrice(BigDecimal.TEN);book.setStatus("INACTIVE");book.setStock(1);
        books.saveAndFlush(book);
        mvc.perform(put("/api/admin/categories/"+id).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With","XMLHttpRequest").contentType("application/json")
                .content(body("  Movies "+suffix+"  ","cinema-"+suffix)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.bookCount").value(1));
        assertEquals(id,books.findById(book.getId()).orElseThrow().getCategory().getId());
        mvc.perform(get("/api/admin/categories").param("q","Movies "+suffix).with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Movies "+suffix))
                .andExpect(jsonPath("$.items[0].bookCount").value(1));
        mvc.perform(delete("/api/admin/categories/"+id).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With","XMLHttpRequest")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_IN_USE"))
                .andExpect(jsonPath("$.detail").value("Không thể xóa thể loại vì còn sách liên kết, bao gồm sách ngừng bán."));
        assertTrue(books.existsById(book.getId()));
        book.setStatus("ACTIVE"); books.saveAndFlush(book);
        mvc.perform(delete("/api/admin/categories/"+id).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With","XMLHttpRequest")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_IN_USE"));
        assertTrue(books.existsById(book.getId()));
    }
    @Test void rejectsDuplicateNameAndSlug() throws Exception {
        String suffix=UUID.randomUUID().toString();create("Unique "+suffix,"unique-"+suffix);
        for(var duplicate:List.of(body(" Unique "+suffix+" ","other-"+suffix),body("Other "+suffix," unique-"+suffix+" "))) {
            mvc.perform(post("/api/admin/categories").with(user("admin").roles("ADMIN"))
                    .header("X-Requested-With","XMLHttpRequest").contentType("application/json").content(duplicate))
                    .andExpect(status().isConflict());
        }
    }
    @Test void validatesInputAndRoles() throws Exception {
        mvc.perform(get("/api/admin/categories")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/categories").with(user("customer").roles("CUSTOMER"))).andExpect(status().isForbidden());
        for(String query:List.of("size=101","size=0","page=-1"))
            mvc.perform(get("/api/admin/categories?"+query).with(user("admin").roles("ADMIN"))).andExpect(status().isBadRequest());
        for(String payload:List.of("{}",body(" ","valid"),body("Name","Invalid_slug"),body("x".repeat(151),"valid"),body("Name","x".repeat(151))))
            mvc.perform(post("/api/admin/categories").with(user("admin").roles("ADMIN"))
                    .header("X-Requested-With","XMLHttpRequest").contentType("application/json").content(payload)).andExpect(status().isBadRequest());
        mvc.perform(delete("/api/admin/categories/2147483647").with(user("admin").roles("ADMIN"))
                .header("X-Requested-With","XMLHttpRequest")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
        mvc.perform(delete("/api/admin/categories/1").header("X-Requested-With","XMLHttpRequest"))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/admin/categories/1").with(user("customer").roles("CUSTOMER"))
                .header("X-Requested-With","XMLHttpRequest")).andExpect(status().isForbidden());
    }
    @Test void deletesEmptyCategory() throws Exception {
        String suffix=UUID.randomUUID().toString();int id=create("Delete "+suffix,"delete-"+suffix);
        mvc.perform(delete("/api/admin/categories/"+id).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With","XMLHttpRequest")).andExpect(status().isNoContent());
        mvc.perform(delete("/api/admin/categories/"+id).with(user("admin").roles("ADMIN"))
                .header("X-Requested-With","XMLHttpRequest")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
        assertFalse(categories.existsById(id));
        var publicList=mvc.perform(get("/api/categories")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertFalse(publicList.contains("delete-"+suffix));
    }
}
