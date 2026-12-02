package com.bookstore.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executor;

@Component
@ConditionalOnProperty(name = "app.mail.enabled", havingValue = "true")
public class RegistrationMailService {
    private static final Logger log = LoggerFactory.getLogger(RegistrationMailService.class);

    public record VerificationOtpRequested(String email, String fullName, String otp) {
    }

    public record RegistrationVerified(String email, String fullName) {
    }

    private final JavaMailSender mailSender;
    private final Executor executor;
    private final String sender;
    private final String frontendBaseUrl;

    public RegistrationMailService(JavaMailSender mailSender,
                                   @Qualifier("registrationMailExecutor") Executor registrationMailExecutor,
                                   @Value("${app.mail.from}") String sender,
                                   @Value("${app.mail.frontend-base-url}") String frontendBaseUrl) {
        this.mailSender = mailSender;
        this.executor = registrationMailExecutor;
        this.sender = sender;
        this.frontendBaseUrl = frontendBaseUrl.replaceAll("/+$", "");
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onVerificationRequested(VerificationOtpRequested event) {
        submit(() -> send(event.email(), "Xác minh email đăng ký EcoBook",
                "Xin chào " + event.fullName() + ",\n\n"
                        + "Mã OTP xác minh email EcoBook của bạn là: " + event.otp()
                        + "\n\nMã có hiệu lực trong 1 phút. Không chia sẻ mã này với bất kỳ ai."
                        + "\nNhập mã tại: " + frontendBaseUrl + "/verify-email?email="
                        + URLEncoder.encode(event.email(), StandardCharsets.UTF_8)));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRegistrationVerified(RegistrationVerified event) {
        submit(() -> send(event.email(), "Đăng ký tài khoản EcoBook thành công",
                "Xin chào " + event.fullName() + ",\n\n"
                        + "Email của bạn đã được xác minh và tài khoản EcoBook đã được kích hoạt."
                        + "\nBạn có thể đăng nhập để tiếp tục sử dụng dịch vụ."));
    }

    private void submit(Runnable task) {
        try {
            executor.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException exception) {
                    log.warn("Registration email delivery failed ({})", exception.getClass().getSimpleName());
                }
            });
        } catch (RuntimeException exception) {
            log.warn("Registration email was not queued ({})", exception.getClass().getSimpleName());
        }
    }

    private void send(String recipient, String subject, String body) {
        var message = new SimpleMailMessage();
        message.setFrom(sender);
        message.setTo(recipient);
        message.setSubject(subject);
        message.setText(body);
        mailSender.send(message);
    }
}
