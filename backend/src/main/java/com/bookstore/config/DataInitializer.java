package com.bookstore.config;

import com.bookstore.entity.Account;
import com.bookstore.repository.AccountRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

@Component
public class DataInitializer implements CommandLineRunner {
    private final AccountRepository accounts;

    private final PasswordEncoder passwords;

    private final String email, password;

    public DataInitializer(AccountRepository a, PasswordEncoder p, @Value("${ADMIN_EMAIL:}") String e,
                           @Value("${ADMIN_PASSWORD:}") String secret) {
        accounts = a;
        passwords = p;
        email = e;
        password = secret;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (email.isBlank() || password.isBlank())
            return;
        if (password.length() < 8 || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)
            throw new IllegalArgumentException("ADMIN_PASSWORD must be 8+ characters and at most 72 UTF-8 bytes");
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        if (accounts.existsByEmail(normalized))
            return;
        var account = new Account();
        account.setEmail(normalized);
        account.setFullName("Quản trị EcoBook");
        account.setPhone("0900000000");
        account.setPasswordHash(passwords.encode(password));
        account.setRole("ADMIN");
        account.setStatus("ACTIVE");
        accounts.save(account);
    }
}
