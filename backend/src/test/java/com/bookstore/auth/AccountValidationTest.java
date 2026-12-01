package com.bookstore.auth;

import com.bookstore.dto.ApiDtos.RegisterRequest;
import com.bookstore.entity.Account;
import jakarta.validation.Validation;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AccountValidationTest {
    private static jakarta.validation.Validator validator;
    private static jakarta.validation.ValidatorFactory factory;

    @BeforeAll
    static void createValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    @Test
    void acceptsActiveAndPendingAccountsWithRequiredConstraints() {
        Account account = validAccount("ACTIVE");
        assertTrue(validator.validate(account).isEmpty());
        account.setStatus("PENDING_VERIFICATION");
        account.setVerificationOtpHash("a".repeat(60));
        account.setVerificationOtpExpiresAt(java.time.Instant.now().plusSeconds(60));
        assertTrue(validator.validate(account).isEmpty());
    }

    @Test
    void rejectsUnsupportedStatusesAndNonAsciiOrInternationalPhones() {
        Account account = validAccount("UNKNOWN");
        assertFalse(validator.validate(account).isEmpty());
        account.setStatus("ACTIVE");
        account.setPhone("+84912345678");
        assertFalse(validator.validate(account).isEmpty());
        account.setPhone("٠٩١٢٣٤٥٦٧٨");
        assertFalse(validator.validate(account).isEmpty());
    }

    @Test
    void normalizesRegistrationIdentityButNeverTrimsPasswords() {
        var request = new RegisterRequest(" Reader ", " Reader@Example.com ", " 0912345678 ",
                " secret ", " secret ");
        assertEquals("Reader", request.fullName());
        assertEquals("reader@example.com", request.email());
        assertEquals("0912345678", request.phone());
        assertEquals(" secret ", request.password());
    }

    @Test
    void verifiesOtpHashLimitsAndPositiveTokenVersion() {
        Account account = validAccount("ACTIVE");
        account.setVerificationOtpHash("a".repeat(256));
        assertFalse(validator.validate(account).isEmpty());
        account.setVerificationOtpHash(null);
        account.setTokenVersion(-1);
        assertFalse(validator.validate(account).isEmpty());
    }

    @Test
    void enforcesNameAddressHashRoleAndStatusLimits() {
        Account account = validAccount("ACTIVE");
        account.setFullName("x".repeat(150));
        account.setAddress("x".repeat(1000));
        assertTrue(validator.validate(account).isEmpty());

        account.setFullName("x".repeat(151));
        assertTrue(validator.validate(account).stream().anyMatch(v -> v.getPropertyPath().toString().equals("fullName")));
        account.setFullName("Reader");
        account.setAddress("x".repeat(1001));
        assertTrue(validator.validate(account).stream().anyMatch(v -> v.getPropertyPath().toString().equals("address")));
        account.setAddress(null);
        account.setPasswordHash(" ");
        assertTrue(validator.validate(account).stream().anyMatch(v -> v.getPropertyPath().toString().equals("passwordHash")));
        account.setPasswordHash("!disabled");
        account.setRole("OWNER");
        assertTrue(validator.validate(account).stream().anyMatch(v -> v.getPropertyPath().toString().equals("role")));
    }

    @Test
    void registrationDtoRejectsBlankAndInvalidEmailFields() {
        var blank = new RegisterRequest(" ", "not-an-email", "+84912345678", "short", "");
        var fields = validator.validate(blank).stream()
                .map(violation -> violation.getPropertyPath().toString()).collect(java.util.stream.Collectors.toSet());
        assertTrue(fields.containsAll(java.util.Set.of("fullName", "email", "phone", "password", "confirmPassword")));
    }

    @Test
    void verificationRequestRequiresExactlySixDigitsAndKeepsLeadingZeroes() {
        var request = new com.bookstore.dto.ApiDtos.VerifyEmailRequest(" Reader@Example.test ", "001234");
        assertEquals("reader@example.test", request.email());
        assertEquals("001234", request.code());
        assertTrue(validator.validate(request).isEmpty());

        var invalid = new com.bookstore.dto.ApiDtos.VerifyEmailRequest("reader@example.test", "12345");
        assertTrue(validator.validate(invalid).stream()
                .anyMatch(violation -> violation.getPropertyPath().toString().equals("code")));
    }

    private static Account validAccount(String status) {
        var account = new Account();
        account.setFullName("Reader");
        account.setEmail("reader@example.test");
        account.setPhone("0912345678");
        account.setPasswordHash("!disabled-seed-account");
        account.setRole("CUSTOMER");
        account.setStatus(status);
        account.setTokenVersion(0);
        return account;
    }
}
