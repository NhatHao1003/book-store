package com.bookstore.service;

import com.bookstore.dto.ApiDtos.*;
import com.bookstore.entity.Account;
import com.bookstore.repository.AccountRepository;
import com.bookstore.security.JwtService;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.exception.BusinessException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.time.Instant;

@Service
public class AuthService {
    private final AccountRepository accounts;

    private final PasswordEncoder passwords;

    private final JwtService jwt;

    private final CatalogMapper mapper;

    public AuthService(AccountRepository a, PasswordEncoder p, JwtService j, CatalogMapper m) {
        accounts = a;
        passwords = p;
        jwt = j;
        mapper = m;
    }

    @Transactional
    public AuthResponse register(RegisterRequest r) {
        String email = r.email().trim().toLowerCase(Locale.ROOT);
        if (!r.password().equals(r.confirmPassword()))
            throw new BusinessException(400, "PASSWORD_MISMATCH", "Xác nhận mật khẩu không khớp.");
        if (r.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)
            throw new BusinessException(400, "PASSWORD_TOO_LONG", "Mật khẩu tối đa 72 byte UTF-8.");
        if (accounts.existsByEmail(email))
            throw new BusinessException(409, "EMAIL_EXISTS", "Email đã được sử dụng.");
        var a = new Account();
        a.setEmail(email);
        a.setFullName(r.fullName().trim());
        a.setPhone(r.phone());
        a.setPasswordHash(passwords.encode(r.password()));
        a.setRole("CUSTOMER");
        a.setStatus("ACTIVE");
        accounts.saveAndFlush(a);
        return new AuthResponse(jwt.issue(a.getId(), a.getTokenVersion()), mapper.account(a));
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest r) {
        var a = accounts.findByEmail(r.email().trim().toLowerCase(Locale.ROOT)).orElseThrow(
                () -> new BusinessException(401, "INVALID_CREDENTIALS", "Email hoặc mật khẩu không chính xác."));
        if (!passwords.matches(r.password(), a.getPasswordHash()))
            throw new BusinessException(401, "INVALID_CREDENTIALS", "Email hoặc mật khẩu không chính xác.");
        if (!"ACTIVE".equals(a.getStatus()))
            throw new BusinessException(403, "ACCOUNT_BLOCKED", "Tài khoản đã bị khóa.");
        return new AuthResponse(jwt.issue(a.getId(), a.getTokenVersion()), mapper.account(a));
    }

    @Transactional(readOnly = true)
    public AccountResponse me(Long id) {
        return mapper.account(accounts.findById(id)
                .orElseThrow(() -> new BusinessException(401, "UNAUTHENTICATED", "Vui lòng đăng nhập lại.")));
    }

    @Transactional
    public AccountResponse updateProfile(Long id, UpdateProfileRequest r) {
        var a = accounts.lockById(id)
                .orElseThrow(() -> new BusinessException(401, "UNAUTHENTICATED", "Vui lòng đăng nhập lại."));
        a.setFullName(r.fullName().trim());
        a.setPhone(r.phone().trim());
        a.setAddress(r.address() == null || r.address().isBlank() ? null : r.address().trim());
        return mapper.account(a);
    }

    @Transactional
    public AuthResponse changePassword(Long id, ChangePasswordRequest r) {
        if (!r.newPassword().equals(r.confirmPassword()))
            throw new BusinessException(400, "PASSWORD_MISMATCH", "Xác nhận mật khẩu không khớp.");
        if (r.newPassword().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)
            throw new BusinessException(400, "PASSWORD_TOO_LONG", "Mật khẩu tối đa 72 byte UTF-8.");
        var a = accounts.lockById(id)
                .orElseThrow(() -> new BusinessException(401, "UNAUTHENTICATED", "Vui lòng đăng nhập lại."));
        if (!passwords.matches(r.currentPassword(), a.getPasswordHash()))
            throw new BusinessException(400, "INVALID_CURRENT_PASSWORD", "Mật khẩu hiện tại không chính xác.");
        a.setPasswordHash(passwords.encode(r.newPassword()));
        a.setTokenVersion(a.getTokenVersion() + 1);
        return new AuthResponse(jwt.issue(a.getId(), a.getTokenVersion()), mapper.account(a));
    }

    @Transactional
    public void logout(Long id) {
        var a = accounts.lockById(id).orElseThrow();
        a.setTokenVersion(a.getTokenVersion() + 1);
    }
}
