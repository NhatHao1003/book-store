package com.bookstore.auth;

import com.bookstore.mail.RegistrationMailService;
import org.junit.jupiter.api.Test;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RegistrationMailServiceTest {
    @Test
    void verificationMailContainsOtpAndKeepsItOutOfSubject() {
        var sender = mock(JavaMailSender.class);
        var service = new RegistrationMailService(sender, Runnable::run,
                "no-reply@example.test", "https://shop.example.test/");

        service.onVerificationRequested(new RegistrationMailService.VerificationOtpRequested(
                "reader@example.test", "Reader", "001234"));

        var message = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender).send(message.capture());
        assertEquals("no-reply@example.test", message.getValue().getFrom());
        assertEquals("reader@example.test", message.getValue().getTo()[0]);
        assertEquals("Xác minh email đăng ký EcoBook", message.getValue().getSubject());
        assertTrue(message.getValue().getText().contains("001234"));
        assertTrue(message.getValue().getText().contains("1 phút"));
        assertTrue(message.getValue().getText().contains(
                "https://shop.example.test/verify-email?email=reader%40example.test"));
        assertFalse(message.getValue().getSubject().contains("001234"));
    }

    @Test
    void verifiedMailDoesNotIncludeCredentialsOrVerificationToken() {
        var sender = mock(JavaMailSender.class);
        var service = new RegistrationMailService(sender, Runnable::run,
                "no-reply@example.test", "https://shop.example.test");

        service.onRegistrationVerified(new RegistrationMailService.RegistrationVerified(
                "reader@example.test", "Reader"));

        var message = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender).send(message.capture());
        assertEquals("Đăng ký tài khoản EcoBook thành công", message.getValue().getSubject());
        assertFalse(message.getValue().getText().contains("JWT"));
        assertFalse(message.getValue().getText().contains("password"));
    }

    @Test
    void mailFailureIsContainedAfterCommit() {
        var sender = mock(JavaMailSender.class);
        doThrow(new org.springframework.mail.MailSendException("SMTP unavailable"))
                .when(sender).send(any(SimpleMailMessage.class));
        var service = new RegistrationMailService(sender, Runnable::run,
                "no-reply@example.test", "https://shop.example.test");

        assertDoesNotThrow(() -> service.onVerificationRequested(
                new RegistrationMailService.VerificationOtpRequested(
                        "reader@example.test", "Reader", "001234")));
    }
}
