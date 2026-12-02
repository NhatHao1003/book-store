package com.bookstore.service;

import com.bookstore.dto.ApiDtos.*;
import com.bookstore.entity.Account;
import com.bookstore.repository.AccountRepository;
import com.bookstore.security.JwtService;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.exception.BusinessException;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Locale;

@Service
public class AuthService {
    private static final String EMAIL_EXISTS_DETAIL =
            "Email đã được sử dụng. Vui lòng đăng nhập hoặc sử dụng email khác.";
    private static final String VERIFICATION_INVALID_DETAIL =
            "Mã OTP không hợp lệ hoặc đã hết hạn. Vui lòng yêu cầu mã mới.";
    private static final int MAX_VERIFICATION_ATTEMPTS = 5;
    private static final int MAX_VERIFICATION_EMAILS_PER_HOUR = 5;
    private static final int OTP_TTL_SECONDS = 60;
    private static final long RESEND_COOLDOWN_SECONDS = 60;
    private static final long SEND_WINDOW_SECONDS = 60 * 60;
    private static final SecureRandom OTP_RANDOM = new SecureRandom();

    private final AccountRepository accounts;

    private final PasswordEncoder passwords;

    private final JwtService jwt;

    private final CatalogMapper mapper;

    private final TransactionTemplate transactions;

    private final Clock clock;

    private final ApplicationEventPublisher events;

    public AuthService(AccountRepository a, PasswordEncoder p, JwtService j, CatalogMapper m,
                       PlatformTransactionManager transactionManager, Clock clock, ApplicationEventPublisher events) {
        accounts = a;
        passwords = p;
        jwt = j;
        mapper = m;
        transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.events = events;
    }

    public RegistrationResponse register(RegisterRequest r) {
        String email = r.email();
        if (!r.password().equals(r.confirmPassword()))
            throw new BusinessException(400, "PASSWORD_MISMATCH", "Xác nhận mật khẩu không khớp.");
        if (r.password().getBytes(StandardCharsets.UTF_8).length > 72)
            throw new BusinessException(400, "PASSWORD_TOO_LONG", "Mật khẩu tối đa 72 byte UTF-8.");
        if (accounts.existsByEmail(email))
            throw emailExists();
        try {
            return transactions.execute(status -> {
                var account = new Account();
                account.setEmail(email);
                account.setFullName(r.fullName());
                account.setPhone(r.phone());
                account.setPasswordHash(passwords.encode(r.password()));
                account.setRole("CUSTOMER");
                account.setStatus("PENDING_VERIFICATION");
                String otp = newVerificationOtp();
                account.setVerificationOtpHash(passwords.encode(otp));
                LocalDateTime now = LocalDateTime.now(clock);
                account.setVerificationOtpExpiresAt(now.plusSeconds(OTP_TTL_SECONDS));
                account.setVerificationLastSentAt(now);
                account.setVerificationSendWindowStartedAt(now);
                account.setVerificationSendCount(1);
                account.setVerificationAttempts(0);
                accounts.saveAndFlush(account);
                events.publishEvent(new RegistrationMailService.VerificationOtpRequested(
                        account.getEmail(), account.getFullName(), otp));
                return new RegistrationResponse("PENDING_VERIFICATION",
                        "Tài khoản đang chờ xác minh. Vui lòng kiểm tra email, kể cả thư rác.");
            });
        } catch (DataIntegrityViolationException exception) {
            if (isEmailUniqueViolation(exception))
                throw emailExists();
            throw exception;
        }
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest r) {
        var a = accounts.findByEmail(r.email()).orElseThrow(
                () -> new BusinessException(401, "INVALID_CREDENTIALS", "Email hoặc mật khẩu không chính xác."));
        if (!passwords.matches(r.password(), a.getPasswordHash()))
            throw new BusinessException(401, "INVALID_CREDENTIALS", "Email hoặc mật khẩu không chính xác.");
        if ("PENDING_VERIFICATION".equals(a.getStatus()))
            throw new BusinessException(403, "EMAIL_NOT_VERIFIED",
                    "Email chưa được xác minh. Vui lòng nhập mã OTP hoặc yêu cầu gửi lại mã.");
        if ("BLOCKED".equals(a.getStatus()))
            throw new BusinessException(403, "ACCOUNT_BLOCKED", "Tài khoản đã bị khóa.");
        return new AuthResponse(jwt.issue(a.getId(), a.getTokenVersion()), mapper.account(a));
    }

    public VerificationResponse verifyEmail(VerifyEmailRequest request) {
        var outcome = transactions.execute(status -> {
            var account = accounts.lockByEmail(request.email()).orElse(null);
            if (account == null || !"PENDING_VERIFICATION".equals(account.getStatus()))
                return VerificationOutcome.failure(verificationInvalid());
            if (account.getVerificationAttempts() >= MAX_VERIFICATION_ATTEMPTS)
                return VerificationOutcome.failure(verificationAttemptsExceeded());
            LocalDateTime now = LocalDateTime.now(clock);
            if (account.getVerificationOtpHash() == null
                    || account.getVerificationOtpExpiresAt() == null
                    || !now.isBefore(account.getVerificationOtpExpiresAt())) {
                account.setVerificationOtpHash(null);
                account.setVerificationOtpExpiresAt(null);
                return VerificationOutcome.failure(verificationInvalid());
            }
            if (!passwords.matches(request.code(), account.getVerificationOtpHash())) {
                int attempts = account.getVerificationAttempts() + 1;
                account.setVerificationAttempts(attempts);
                if (attempts >= MAX_VERIFICATION_ATTEMPTS) {
                    account.setVerificationOtpHash(null);
                    account.setVerificationOtpExpiresAt(null);
                    return VerificationOutcome.failure(verificationAttemptsExceeded());
                }
                return VerificationOutcome.failure(verificationInvalid());
            }
            account.setStatus("ACTIVE");
            account.setVerificationOtpHash(null);
            account.setVerificationOtpExpiresAt(null);
            account.setVerificationAttempts(0);
            events.publishEvent(new RegistrationMailService.RegistrationVerified(
                    account.getEmail(), account.getFullName()));
            return VerificationOutcome.success();
        });
        if (outcome.failure() != null)
            throw outcome.failure();
        return outcome.response();
    }

    @Transactional
    public VerificationResponse resendVerification(ResendVerificationRequest request) {
        accounts.lockByEmail(request.email()).ifPresent(account -> {
            if (!"PENDING_VERIFICATION".equals(account.getStatus()))
                return;
            LocalDateTime now = LocalDateTime.now(clock);
            if (account.getVerificationLastSentAt() != null
                    && now.isBefore(account.getVerificationLastSentAt().plusSeconds(RESEND_COOLDOWN_SECONDS)))
                return;
            LocalDateTime windowStartedAt = account.getVerificationSendWindowStartedAt();
            int sendCount = account.getVerificationSendCount();
            if (windowStartedAt == null || !now.isBefore(windowStartedAt.plusSeconds(SEND_WINDOW_SECONDS))) {
                windowStartedAt = now;
                sendCount = 0;
                account.setVerificationSendWindowStartedAt(windowStartedAt);
                account.setVerificationSendCount(0);
            }
            if (sendCount >= MAX_VERIFICATION_EMAILS_PER_HOUR)
                return;
            String otp = newVerificationOtp();
            account.setVerificationOtpHash(passwords.encode(otp));
            account.setVerificationOtpExpiresAt(now.plusSeconds(OTP_TTL_SECONDS));
            account.setVerificationLastSentAt(now);
            account.setVerificationSendCount(sendCount + 1);
            account.setVerificationAttempts(0);
            events.publishEvent(new RegistrationMailService.VerificationOtpRequested(
                    account.getEmail(), account.getFullName(), otp));
        });
        return new VerificationResponse(
                "Nếu tài khoản cần xác minh, mã OTP sẽ được gửi khi có thể.");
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
        if (r.newPassword().getBytes(StandardCharsets.UTF_8).length > 72)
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

    private static BusinessException emailExists() {
        return new BusinessException(409, "EMAIL_EXISTS", EMAIL_EXISTS_DETAIL);
    }

    private static BusinessException verificationInvalid() {
        return new BusinessException(400, "EMAIL_VERIFICATION_INVALID_OR_EXPIRED", VERIFICATION_INVALID_DETAIL);
    }

    private static BusinessException verificationAttemptsExceeded() {
        return new BusinessException(400, "EMAIL_VERIFICATION_ATTEMPTS_EXCEEDED",
                "Bạn đã nhập sai quá số lần cho phép. Vui lòng yêu cầu mã OTP mới.");
    }

    private static String newVerificationOtp() {
        return String.format(Locale.ROOT, "%06d", OTP_RANDOM.nextInt(1_000_000));
    }

    private record VerificationOutcome(VerificationResponse response, BusinessException failure) {
        private static VerificationOutcome success() {
            return new VerificationOutcome(new VerificationResponse(
                    "Email đã được xác minh. Bạn có thể đăng nhập."), null);
        }

        private static VerificationOutcome failure(BusinessException failure) {
            return new VerificationOutcome(null, failure);
        }
    }

    private static boolean isEmailUniqueViolation(DataIntegrityViolationException exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof java.sql.SQLException sql && sql.getErrorCode() == 1062) {
                String message = sql.getMessage() == null ? "" : sql.getMessage().toLowerCase(Locale.ROOT);
                return message.contains("`email`") || message.contains("'email'")
                        || message.contains("accounts.email") || message.contains("uk_accounts_email");
            }
        }
        return false;
    }
}
