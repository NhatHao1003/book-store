package com.bookstore.auth;

import com.bookstore.dto.ApiDtos.RegisterRequest;
import com.bookstore.dto.ApiDtos.ResendVerificationRequest;
import com.bookstore.dto.ApiDtos.VerifyEmailRequest;
import com.bookstore.entity.Account;
import com.bookstore.exception.BusinessException;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.repository.AccountRepository;
import com.bookstore.security.JwtService;
import com.bookstore.service.AuthService;
import com.bookstore.mail.RegistrationMailService;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EmailVerificationServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-01T12:00:00Z");
    private static final String EMAIL = "reader@example.test";

    @Test
    void registrationStoresOnlyAnEncodedSixDigitOtpAndDoesNotReturnAuthentication() {
        var accounts = mock(AccountRepository.class);
        when(accounts.existsByEmail(EMAIL)).thenReturn(false);
        var passwords = passwordEncoder();
        var events = mock(ApplicationEventPublisher.class);
        var service = service(accounts, passwords, events);

        var response = service.register(new RegisterRequest("Reader", " Reader@Example.test ",
                "0912345678", "secret1", "secret1"));

        assertEquals("PENDING_VERIFICATION", response.status());
        var accountCaptor = org.mockito.ArgumentCaptor.forClass(Account.class);
        verify(accounts).saveAndFlush(accountCaptor.capture());
        Account saved = accountCaptor.getValue();
        assertEquals("PENDING_VERIFICATION", saved.getStatus());
        assertEquals(NOW.plusSeconds(60), saved.getVerificationOtpExpiresAt());
        assertEquals(NOW, saved.getVerificationSendWindowStartedAt());
        assertEquals(NOW, saved.getVerificationLastSentAt());
        assertEquals(1, saved.getVerificationSendCount());
        assertEquals(0, saved.getVerificationAttempts());
        var eventCaptor = org.mockito.ArgumentCaptor.forClass(Object.class);
        verify(events).publishEvent(eventCaptor.capture());
        var mail = (RegistrationMailService.VerificationOtpRequested) eventCaptor.getValue();
        assertTrue(mail.otp().matches("[0-9]{6}"));
        assertEquals(encoded(mail.otp()), saved.getVerificationOtpHash());
        assertNotEquals(mail.otp(), saved.getVerificationOtpHash());
        assertEquals(EMAIL, mail.email());
    }

    @Test
    void validOtpActivatesPendingAccountOnceAndClearsOtp() {
        String otp = "012345";
        var account = accountWithOtp(otp);
        var accounts = mock(AccountRepository.class);
        when(accounts.lockByEmail(EMAIL)).thenReturn(Optional.of(account));
        var events = mock(ApplicationEventPublisher.class);
        var service = service(accounts, passwordEncoder(), events);

        var response = service.verifyEmail(new VerifyEmailRequest(EMAIL, otp));

        assertEquals("ACTIVE", account.getStatus());
        assertNull(account.getVerificationOtpHash());
        assertNull(account.getVerificationOtpExpiresAt());
        assertEquals(0, account.getVerificationAttempts());
        assertTrue(response.message().contains("đăng nhập"));
        var reused = assertThrows(BusinessException.class,
                () -> service.verifyEmail(new VerifyEmailRequest(EMAIL, otp)));
        assertEquals("EMAIL_VERIFICATION_INVALID_OR_EXPIRED", reused.code);
        verify(events).publishEvent(isA(RegistrationMailService.RegistrationVerified.class));
    }

    @Test
    void wrongOtpAttemptsAreCommittedAndFifthFailureInvalidatesTheCode() {
        var account = accountWithOtp("012345");
        var accounts = mock(AccountRepository.class);
        when(accounts.lockByEmail(EMAIL)).thenReturn(Optional.of(account));
        var service = service(accounts, passwordEncoder(), mock(ApplicationEventPublisher.class));

        for (int attempt = 1; attempt <= 5; attempt++) {
            var failure = assertThrows(BusinessException.class,
                    () -> service.verifyEmail(new VerifyEmailRequest(EMAIL, "999999")));
            assertEquals(attempt == 5
                    ? "EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED"
                    : "EMAIL_VERIFICATION_INVALID_OR_EXPIRED", failure.code);
            assertEquals(attempt, account.getVerificationAttempts());
        }
        assertNull(account.getVerificationOtpHash());
        assertNull(account.getVerificationOtpExpiresAt());
        var locked = assertThrows(BusinessException.class,
                () -> service.verifyEmail(new VerifyEmailRequest(EMAIL, "012345")));
        assertEquals("EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED", locked.code);
    }

    @Test
    void otpExpiresAtTheExactExpiryInstant() {
        var account = accountWithOtp("012345");
        account.setVerificationOtpExpiresAt(NOW);
        var accounts = mock(AccountRepository.class);
        when(accounts.lockByEmail(EMAIL)).thenReturn(Optional.of(account));

        var exception = assertThrows(BusinessException.class,
                () -> service(accounts, passwordEncoder(), mock(ApplicationEventPublisher.class))
                        .verifyEmail(new VerifyEmailRequest(EMAIL, "012345")));

        assertEquals("EMAIL_VERIFICATION_INVALID_OR_EXPIRED", exception.code);
        assertEquals("PENDING_VERIFICATION", account.getStatus());
        assertNull(account.getVerificationOtpHash());
    }

    @Test
    void resendUsesSameResponseAndDoesNotRotateOtpDuringCooldown() {
        var account = accountWithOtp("123456");
        account.setVerificationLastSentAt(NOW.minusSeconds(59));
        String oldHash = account.getVerificationOtpHash();
        var accounts = mock(AccountRepository.class);
        when(accounts.lockByEmail(EMAIL)).thenReturn(Optional.of(account));
        var events = mock(ApplicationEventPublisher.class);

        var response = service(accounts, passwordEncoder(), events)
                .resendVerification(new ResendVerificationRequest(" Reader@Example.test "));

        assertTrue(response.message().contains("Nếu tài khoản"));
        assertEquals(oldHash, account.getVerificationOtpHash());
        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void resendAtCooldownBoundaryReplacesOtpAndResetsAttemptCount() {
        var account = accountWithOtp("123456");
        account.setVerificationLastSentAt(NOW.minusSeconds(60));
        account.setVerificationAttempts(3);
        String oldHash = account.getVerificationOtpHash();
        var accounts = mock(AccountRepository.class);
        when(accounts.lockByEmail(EMAIL)).thenReturn(Optional.of(account));
        var events = mock(ApplicationEventPublisher.class);
        var passwords = passwordEncoder();
        var service = service(accounts, passwords, events);

        service.resendVerification(new ResendVerificationRequest(EMAIL));

        assertNotEquals(oldHash, account.getVerificationOtpHash());
        assertEquals(NOW, account.getVerificationLastSentAt());
        assertEquals(NOW.plusSeconds(60), account.getVerificationOtpExpiresAt());
        assertEquals(2, account.getVerificationSendCount());
        assertEquals(0, account.getVerificationAttempts());
        var event = org.mockito.ArgumentCaptor.forClass(Object.class);
        verify(events).publishEvent(event.capture());
        var requested = (RegistrationMailService.VerificationOtpRequested) event.getValue();
        assertTrue(requested.otp().matches("[0-9]{6}"));
        assertEquals(encoded(requested.otp()), account.getVerificationOtpHash());
        assertFalse(passwords.matches("123456", account.getVerificationOtpHash()));
    }

    @Test
    void resendRateLimitBlocksMoreThanFiveEmailsInOneHour() {
        var account = accountWithOtp("123456");
        account.setVerificationLastSentAt(NOW.minusSeconds(60));
        account.setVerificationSendCount(5);
        account.setVerificationSendWindowStartedAt(NOW.minusSeconds(300));
        String oldHash = account.getVerificationOtpHash();
        var accounts = mock(AccountRepository.class);
        when(accounts.lockByEmail(EMAIL)).thenReturn(Optional.of(account));
        var events = mock(ApplicationEventPublisher.class);

        var response = service(accounts, passwordEncoder(), events)
                .resendVerification(new ResendVerificationRequest(EMAIL));

        assertTrue(response.message().contains("Nếu tài khoản"));
        assertEquals(oldHash, account.getVerificationOtpHash());
        assertEquals(5, account.getVerificationSendCount());
        verify(events, never()).publishEvent(any(Object.class));
    }

    private static AuthService service(AccountRepository accounts, PasswordEncoder passwords,
                                       ApplicationEventPublisher events) {
        var transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any(TransactionDefinition.class))).thenReturn(new SimpleTransactionStatus());
        return new AuthService(accounts, passwords, mock(JwtService.class), mock(CatalogMapper.class),
                transactions, Clock.fixed(NOW, ZoneOffset.UTC), events);
    }

    private static Account accountWithOtp(String otp) {
        var account = new Account();
        account.setId(7L);
        account.setEmail(EMAIL);
        account.setFullName("Reader");
        account.setStatus("PENDING_VERIFICATION");
        account.setVerificationOtpHash(encoded(otp));
        account.setVerificationOtpExpiresAt(NOW.plusSeconds(60));
        account.setVerificationLastSentAt(NOW);
        account.setVerificationSendWindowStartedAt(NOW);
        account.setVerificationSendCount(1);
        account.setVerificationAttempts(0);
        return account;
    }

    private static PasswordEncoder passwordEncoder() {
        var passwords = mock(PasswordEncoder.class);
        when(passwords.encode(anyString())).thenAnswer(invocation -> encoded(invocation.getArgument(0)));
        when(passwords.matches(anyString(), anyString())).thenAnswer(invocation ->
                encoded(invocation.getArgument(0)).equals(invocation.getArgument(1)));
        return passwords;
    }

    private static String encoded(String value) {
        return "encoded:" + value;
    }
}
