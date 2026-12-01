package com.bookstore.auth;

import com.bookstore.entity.Account;
import com.bookstore.repository.AccountRepository;
import com.bookstore.dto.ApiDtos.RegisterRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ContextConfiguration;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest(properties = {
        "spring.config.import=",
        "spring.datasource.url=${TEST_DB_URL:jdbc:h2:mem:email_verification;MODE=MySQL;DB_CLOSE_DELAY=-1}",
        "spring.datasource.driver-class-name=${TEST_DB_DRIVER:org.h2.Driver}",
        "spring.datasource.username=${TEST_DB_USER:sa}",
        "spring.datasource.password=${TEST_DB_PASSWORD:}",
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
@ContextConfiguration(initializers = com.bookstore.CommerceApiTest.TestDatabaseGuard.class)
@EnabledIfEnvironmentVariable(named = "TEST_DB_URL", matches = "jdbc:mariadb://[^/]+/ecobook_test(?:\\?.*)?")
class EmailVerificationConcurrencyTest {
    @Autowired MockMvc mvc;
    @Autowired AccountRepository accounts;
    @Autowired ObjectMapper json;
    @Autowired ApplicationEvents events;
    @Autowired PasswordEncoder passwords;

    @Test
    void simultaneousVerificationActivatesOnlyOnce() throws Exception {
        String otp = "012345";
        var account = new Account();
        account.setFullName("Concurrent Reader");
        account.setEmail(UUID.randomUUID() + "@example.test");
        account.setPhone("0912345678");
        account.setPasswordHash("!disabled");
        account.setRole("CUSTOMER");
        account.setStatus("PENDING_VERIFICATION");
        account.setVerificationOtpHash(passwords.encode(otp));
        account.setVerificationOtpExpiresAt(Instant.now().plusSeconds(60));
        account.setVerificationLastSentAt(Instant.now());
        account.setVerificationSendWindowStartedAt(Instant.now());
        account.setVerificationSendCount(1);
        accounts.saveAndFlush(account);

        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var requests = List.of(
                    pool.submit(() -> verify(account.getEmail(), otp, ready, start)),
                    pool.submit(() -> verify(account.getEmail(), otp, ready, start)));
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            var statuses = List.of(requests.get(0).get(30, TimeUnit.SECONDS),
                    requests.get(1).get(30, TimeUnit.SECONDS));
            assertEquals(1, statuses.stream().filter(status -> status == 200).count());
            assertEquals(1, statuses.stream().filter(status -> status == 400).count());
            assertEquals("ACTIVE", accounts.findById(account.getId()).orElseThrow().getStatus());
            assertNull(accounts.findById(account.getId()).orElseThrow().getVerificationOtpHash());
            assertEquals(1, events.stream(com.bookstore.mail.RegistrationMailService.RegistrationVerified.class).count());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void simultaneousResendsRotateAndSendOnlyOneOtp() throws Exception {
        var account = new Account();
        account.setFullName("Concurrent Reader");
        account.setEmail(UUID.randomUUID() + "@example.test");
        account.setPhone("0912345678");
        account.setPasswordHash("!disabled");
        account.setRole("CUSTOMER");
        account.setStatus("PENDING_VERIFICATION");
        account.setVerificationOtpHash(passwords.encode("111111"));
        account.setVerificationOtpExpiresAt(Instant.now().plusSeconds(60));
        account.setVerificationLastSentAt(Instant.now().minusSeconds(60));
        account.setVerificationSendWindowStartedAt(Instant.now().minusSeconds(300));
        account.setVerificationSendCount(1);
        accounts.saveAndFlush(account);

        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var requests = List.of(
                    pool.submit(() -> resend(account.getEmail(), ready, start)),
                    pool.submit(() -> resend(account.getEmail(), ready, start)));
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            assertEquals(202, requests.get(0).get(30, TimeUnit.SECONDS));
            assertEquals(202, requests.get(1).get(30, TimeUnit.SECONDS));
            var stored = accounts.findById(account.getId()).orElseThrow();
            assertEquals(2, stored.getVerificationSendCount());
            var otpEmails = events.stream(com.bookstore.mail.RegistrationMailService.VerificationOtpRequested.class)
                    .filter(event -> event.email().equals(account.getEmail())).toList();
            assertEquals(1, otpEmails.size());
            assertTrue(passwords.matches(otpEmails.get(0).otp(), stored.getVerificationOtpHash()));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void simultaneousRegistrationForOneEmailCreatesExactlyOnePendingAccount() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var requests = List.of(
                    pool.submit(() -> register(email, ready, start)),
                    pool.submit(() -> register(email, ready, start)));
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            var results = List.of(requests.get(0).get(30, TimeUnit.SECONDS),
                    requests.get(1).get(30, TimeUnit.SECONDS));
            assertEquals(1, results.stream().filter(result -> result.status() == 201).count());
            assertEquals(1, results.stream().filter(result -> result.status() == 409
                    && "EMAIL_EXISTS".equals(result.code())).count());
            var stored = accounts.findByEmail(email).orElseThrow();
            assertEquals("PENDING_VERIFICATION", stored.getStatus());
            assertTrue(stored.getVerificationOtpHash().length() >= 60);
        } finally {
            pool.shutdownNow();
        }
    }

    private int verify(String email, String otp, CountDownLatch ready, CountDownLatch start) throws Exception {
        ready.countDown();
        assertTrue(start.await(10, TimeUnit.SECONDS));
        return mvc.perform(post("/api/auth/verify-email")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content(json.writeValueAsString(new com.bookstore.dto.ApiDtos.VerifyEmailRequest(email, otp))))
                .andReturn().getResponse().getStatus();
    }

    private int resend(String email, CountDownLatch ready, CountDownLatch start) throws Exception {
        ready.countDown();
        assertTrue(start.await(10, TimeUnit.SECONDS));
        return mvc.perform(post("/api/auth/resend-verification")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content(json.writeValueAsString(
                                new com.bookstore.dto.ApiDtos.ResendVerificationRequest(email))))
                .andReturn().getResponse().getStatus();
    }

    private RegistrationResult register(String email, CountDownLatch ready, CountDownLatch start) throws Exception {
        ready.countDown();
        assertTrue(start.await(10, TimeUnit.SECONDS));
        var result = mvc.perform(post("/api/auth/register")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .contentType("application/json")
                        .content(json.writeValueAsString(new RegisterRequest(
                                "Concurrent Reader", email, "0912345678", "TestPass123", "TestPass123"))))
                .andReturn();
        String body = result.getResponse().getContentAsString();
        return new RegistrationResult(result.getResponse().getStatus(),
                json.readTree(body).path("code").asText());
    }

    private record RegistrationResult(int status, String code) {
    }

}
