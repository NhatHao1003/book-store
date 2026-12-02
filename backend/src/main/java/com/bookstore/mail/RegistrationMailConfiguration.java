package com.bookstore.mail;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.net.URI;
import java.time.Clock;
import java.util.concurrent.Executor;

@Configuration
public class RegistrationMailConfiguration {
    @Bean
    Clock applicationClock() {
        return Clock.systemDefaultZone();
    }

    @Bean
    @ConditionalOnProperty(name = "app.mail.enabled", havingValue = "true")
    Executor registrationMailExecutor() {
        var executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("registration-mail-");
        executor.setRejectedExecutionHandler(new java.util.concurrent.ThreadPoolExecutor.AbortPolicy());
        executor.initialize();
        return executor;
    }

    @Bean
    @ConditionalOnProperty(name = "app.mail.enabled", havingValue = "true")
    MailConfigurationValidation mailConfigurationValidation(
            @Value("${spring.mail.host:}") String host,
            @Value("${app.mail.from:}") String from,
            @Value("${app.mail.frontend-base-url:}") String frontendBaseUrl) {
        if (host.isBlank() || from.isBlank() || frontendBaseUrl.isBlank())
            throw new IllegalStateException("MAIL_ENABLED=true requires SMTP_HOST, MAIL_FROM, and MAIL_FRONTEND_BASE_URL.");
        URI uri;
        try {
            uri = URI.create(frontendBaseUrl);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException("MAIL_FRONTEND_BASE_URL must be an absolute trusted URL.", exception);
        }
        if (!uri.isAbsolute() || uri.getHost() == null || uri.getUserInfo() != null
                || uri.getQuery() != null || uri.getFragment() != null
                || !("https".equalsIgnoreCase(uri.getScheme())
                || ("http".equalsIgnoreCase(uri.getScheme())
                && ("localhost".equalsIgnoreCase(uri.getHost()) || "127.0.0.1".equals(uri.getHost())))))
            throw new IllegalStateException("MAIL_FRONTEND_BASE_URL must use HTTPS except for localhost development.");
        return new MailConfigurationValidation();
    }

    static final class MailConfigurationValidation {
    }
}
