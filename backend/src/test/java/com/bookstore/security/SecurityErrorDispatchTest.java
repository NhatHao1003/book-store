package com.bookstore.security;

import com.bookstore.CommerceApiTest;
import com.bookstore.entity.Account;
import com.bookstore.repository.AccountRepository;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import java.util.UUID;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.config.import=", "spring.datasource.url=jdbc:h2:mem:security_errors;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=", "ADMIN_PASSWORD=", "app.search.semantic.enabled=false", "app.ai.chat.enabled=false",
        "app.payments.sepay.enabled=false", "app.payments.sepay.virtual-account=" })
@AutoConfigureMockMvc
@ContextConfiguration(initializers = CommerceApiTest.TestDatabaseGuard.class)
class SecurityErrorDispatchTest {
    @Autowired MockMvc mvc;
    @Autowired AccountRepository accounts;
    @Autowired JwtService jwt;

    @Test void preservesOriginalStatusOnServletErrorDispatch() throws Exception {
        for (int status : new int[]{404, 500}) {
            mvc.perform(get("/error").with(request -> { request.setDispatcherType(DispatcherType.ERROR); return request; })
                            .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, status)
                            .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/api/admin/missing-route"))
                    .andExpect(status().is(status))
                    .andExpect(jsonPath("$.status").value(status));
        }
    }

    @Test void keepsDirectRequestsProtectedAndBothAdminPagesAccessibleWithJwt() throws Exception {
        mvc.perform(get("/error")).andExpect(status().isUnauthorized());
        for (String path : new String[]{"/api/admin/categories", "/api/admin/promotions"}) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).header("Authorization", "Bearer invalid"))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
        }
        var admin = new Account();
        admin.setFullName("Admin test");
        admin.setEmail(UUID.randomUUID() + "@example.test");
        admin.setPhone("0901234567");
        admin.setPasswordHash("!test");
        admin.setRole("ADMIN");
        admin.setStatus("ACTIVE");
        accounts.saveAndFlush(admin);
        String token = jwt.issue(admin.getId(), admin.getTokenVersion());
        for (String path : new String[]{"/api/admin/categories", "/api/admin/promotions"})
            mvc.perform(get(path).header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.items").isArray());
    }
}
