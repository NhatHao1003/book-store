package com.bookstore.controller;

import com.bookstore.service.AuthService;
import com.bookstore.dto.ApiDtos.*;
import com.bookstore.exception.BusinessException;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService auth;

    public AuthController(AuthService a) {
        auth = a;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public RegistrationResponse register(Authentication current, @Valid @RequestBody RegisterRequest r) {
        if (current != null)
            throw new BusinessException(409, "ALREADY_AUTHENTICATED", "Bạn đã đăng nhập.");
        return auth.register(r);
    }

    @PostMapping("/verify-email")
    public VerificationResponse verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
        return auth.verifyEmail(request);
    }

    @PostMapping("/resend-verification")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public VerificationResponse resendVerification(@Valid @RequestBody ResendVerificationRequest request) {
        return auth.resendVerification(request);
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest r, HttpServletRequest request) {
        var result = auth.login(r);
        if (request.getSession(false) != null)
            request.changeSessionId();
        return result;
    }

    @GetMapping("/me")
    public AccountResponse me(Authentication a) {
        return auth.me((Long) a.getPrincipal());
    }

    @PutMapping("/profile")
    public AccountResponse updateProfile(Authentication a, @Valid @RequestBody UpdateProfileRequest r) {
        return auth.updateProfile((Long) a.getPrincipal(), r);
    }

    @PutMapping("/password")
    public AuthResponse changePassword(Authentication a, @Valid @RequestBody ChangePasswordRequest r) {
        return auth.changePassword((Long) a.getPrincipal(), r);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(Authentication a, HttpServletRequest r) {
        auth.logout((Long) a.getPrincipal());
        var s = r.getSession(false);
        if (s != null)
            s.invalidate();
    }
}
