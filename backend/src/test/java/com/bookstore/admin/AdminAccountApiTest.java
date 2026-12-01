package com.bookstore.admin;

import com.bookstore.entity.Account;
import com.bookstore.repository.AccountRepository;
import com.bookstore.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"spring.config.import=","spring.datasource.url=jdbc:h2:mem:admin_accounts;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver","spring.datasource.username=sa","spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop","app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=","ADMIN_PASSWORD=","app.search.semantic.enabled=false","app.ai.chat.enabled=false"})
@AutoConfigureMockMvc
class AdminAccountApiTest {
    @Autowired MockMvc mvc;
    @Autowired AccountRepository accounts;
    @Autowired JwtService jwt;
    Account account(String role) {
        var a=new Account(); a.setFullName("Customer"); a.setEmail(UUID.randomUUID()+"@example.test");
        a.setRole(role); a.setStatus("ACTIVE"); a.setPasswordHash("!disabled-test"); a.setPhone("0901234567");
        return accounts.save(a);
    }
    void setStatus(long id,String status) throws Exception {
        mvc.perform(put("/api/admin/accounts/"+id+"/status").with(user("admin").roles("ADMIN"))
                .header("X-Requested-With","XMLHttpRequest").contentType("application/json")
                .content("{\"status\":\""+status+"\"}")).andExpect(status().isOk());
    }
    @Test void unblockingDoesNotRestoreOldJwt() throws Exception {
        var a=account("CUSTOMER"); String token=jwt.issue(a.getId(),a.getTokenVersion());
        setStatus(a.getId(),"BLOCKED"); setStatus(a.getId(),"BLOCKED");
        assertEquals(1,accounts.findById(a.getId()).orElseThrow().getTokenVersion());
        mvc.perform(get("/api/me").header("Authorization","Bearer "+token)).andExpect(status().isForbidden());
        setStatus(a.getId(),"ACTIVE");
        mvc.perform(get("/api/me").header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
    }
    @Test void refusesAdminTargetsAndNeverLeaksPassword() throws Exception {
        var a=account("ADMIN");
        mvc.perform(put("/api/admin/accounts/"+a.getId()+"/status").with(user("admin").roles("ADMIN"))
                .header("X-Requested-With","XMLHttpRequest").contentType("application/json").content("{\"status\":\"BLOCKED\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/accounts").with(user("admin").roles("ADMIN"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].passwordHash").doesNotExist());
    }
}
