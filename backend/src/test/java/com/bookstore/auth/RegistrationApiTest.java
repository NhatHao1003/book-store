package com.bookstore.auth;

import com.bookstore.dto.ApiDtos.LoginRequest;
import com.bookstore.entity.Account;
import com.bookstore.repository.AccountRepository;
import com.bookstore.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import java.util.Locale;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.config.import=",
        "spring.datasource.url=jdbc:h2:mem:registration_api;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "app.mail.enabled=false",
        "ADMIN_EMAIL=",
        "ADMIN_PASSWORD=",
        "app.search.semantic.enabled=false",
        "app.ai.chat.enabled=false"
})
@AutoConfigureMockMvc
@RecordApplicationEvents
class RegistrationApiTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired AccountRepository accounts;
    @Autowired JwtService jwt;
    @Autowired PasswordEncoder passwords;
    @Autowired ApplicationEvents events;

    @Test
    void registrationNormalizesEmailIgnoresPrivilegeFieldsAndDoesNotAuthenticate() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        String body = """
                {"fullName":" Test Reader ","email":" %s ","phone":"0912345678",
                 "password":"TestPass123","confirmPassword":"TestPass123","role":"ADMIN","status":"ACTIVE"}
                """.formatted(email.toUpperCase(Locale.ROOT));
        mvc.perform(post("/api/auth/register").header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json").content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_VERIFICATION"))
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(jsonPath("$.user").doesNotExist())
                .andExpect(jsonPath("$.otp").doesNotExist())
                .andExpect(jsonPath("$.code").doesNotExist());

        var account = accounts.findByEmail(email).orElseThrow();
        assertEquals("CUSTOMER", account.getRole());
        assertEquals("PENDING_VERIFICATION", account.getStatus());
        mvc.perform(post("/api/auth/login").header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content(json.writeValueAsString(new LoginRequest(email, "wrong-password"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        mvc.perform(post("/api/auth/login").header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content(json.writeValueAsString(new LoginRequest(email, "TestPass123"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));
        var otpEmail = events.stream(com.bookstore.mail.RegistrationMailService.VerificationOtpRequested.class)
                .filter(event -> event.email().equals(email)).findFirst().orElseThrow();
        assertTrue(otpEmail.otp().matches("[0-9]{6}"));
        assertNotEquals(otpEmail.otp(), account.getVerificationOtpHash());
        assertTrue(passwords.matches(otpEmail.otp(), account.getVerificationOtpHash()));
        String wrongOtp = otpEmail.otp().equals("000000") ? "000001" : "000000";
        mvc.perform(post("/api/auth/verify-email").header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content(json.writeValueAsString(
                                new com.bookstore.dto.ApiDtos.VerifyEmailRequest(email, wrongOtp))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("EMAIL_VERIFICATION_INVALID_OR_EXPIRED"));
        assertEquals(1, accounts.findByEmail(email).orElseThrow().getVerificationAttempts());
        mvc.perform(post("/api/auth/verify-email").header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content(json.writeValueAsString(
                                new com.bookstore.dto.ApiDtos.VerifyEmailRequest(email, otpEmail.otp()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Email đã được xác minh. Bạn có thể đăng nhập."));
        assertEquals("ACTIVE", accounts.findByEmail(email).orElseThrow().getStatus());
        mvc.perform(post("/api/auth/login").header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content(json.writeValueAsString(new LoginRequest(email, "TestPass123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty());
        mvc.perform(post("/api/auth/register").header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content("""
                                {"fullName":"Other","email":"%s","phone":"0912345679",
                                 "password":"Different123","confirmPassword":"Different123"}
                                """.formatted(email.toUpperCase(Locale.ROOT))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_EXISTS"))
                .andExpect(jsonPath("$.detail").value(
                        "Email đã được sử dụng. Vui lòng đăng nhập hoặc sử dụng email khác."));
    }

    @Test
    void pendingJwtIsUnverifiedButBlockedJwtKeepsExistingError() throws Exception {
        var account = new Account();
        account.setFullName("Pending Reader");
        account.setEmail(UUID.randomUUID() + "@example.test");
        account.setPhone("0912345678");
        account.setPasswordHash("!disabled");
        account.setRole("CUSTOMER");
        account.setStatus("PENDING_VERIFICATION");
        accounts.saveAndFlush(account);
        String token = jwt.issue(account.getId(), account.getTokenVersion());

        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));
        account.setStatus("BLOCKED");
        accounts.saveAndFlush(account);
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_BLOCKED"));
    }

    @Test
    void existingActiveAccountLoginContractIsUnchangedAndBlockedAccountsRemainBlocked() throws Exception {
        var account = new Account();
        account.setFullName("Existing Reader");
        account.setEmail(UUID.randomUUID() + "@example.test");
        account.setPhone("0912345678");
        account.setPasswordHash(passwords.encode("Existing123"));
        account.setRole("CUSTOMER");
        account.setStatus("ACTIVE");
        accounts.saveAndFlush(account);

        mvc.perform(post("/api/auth/login").header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content(json.writeValueAsString(new LoginRequest(account.getEmail(), "Existing123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.email").value(account.getEmail()));
        account.setStatus("BLOCKED");
        accounts.saveAndFlush(account);
        mvc.perform(post("/api/auth/login").header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content(json.writeValueAsString(new LoginRequest(account.getEmail(), "Existing123"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_BLOCKED"));
    }

    @Test
    void resendResponseDoesNotRevealWhetherEmailExists() throws Exception {
        String missing = UUID.randomUUID() + "@example.test";
        String pending = UUID.randomUUID() + "@example.test";
        mvc.perform(post("/api/auth/register").header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content(json.writeValueAsString(new com.bookstore.dto.ApiDtos.RegisterRequest(
                                "Pending Reader", pending, "0912345678", "TestPass123", "TestPass123"))))
                .andExpect(status().isCreated());

        String missingResponse = mvc.perform(post("/api/auth/resend-verification")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content(json.writeValueAsString(new com.bookstore.dto.ApiDtos.ResendVerificationRequest(missing))))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        String pendingResponse = mvc.perform(post("/api/auth/resend-verification")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content(json.writeValueAsString(new com.bookstore.dto.ApiDtos.ResendVerificationRequest(pending))))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        assertEquals(json.readTree(missingResponse).get("message").asText(),
                json.readTree(pendingResponse).get("message").asText());
    }
}
