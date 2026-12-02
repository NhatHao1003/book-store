package com.bookstore.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Entity
@Table(name = "accounts")
@Getter
@Setter
public class Account {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    @Size(max = 150)
    @Column(name = "full_name", length = 150)
    private String fullName;

    @NotBlank
    @Email
    @Size(max = 255)
    @Column(nullable = false, unique = true, length = 255)
    private String email;

    @NotBlank
    @Pattern(regexp = "0[0-9]{9}")
    @Size(max = 255)
    @Column(nullable = false, length = 255)
    private String phone;

    @Size(max = 1000)
    @Column(length = 1000)
    private String address;

    @NotBlank
    @Size(max = 255)
    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @NotBlank
    @Pattern(regexp = "CUSTOMER|ADMIN")
    @Size(max = 32)
    @Column(nullable = false, length = 32)
    private String role;

    @NotBlank
    @Pattern(regexp = "PENDING_VERIFICATION|ACTIVE|BLOCKED")
    @Size(max = 32)
    @Column(nullable = false, length = 32)
    private String status;

    @PositiveOrZero
    @Column(name = "token_version", nullable = false)
    private long tokenVersion;

    @Size(max = 255)
    @Column(name = "verification_otp_hash", length = 255)
    private String verificationOtpHash;

    @Column(name = "verification_otp_expires_at")
    private LocalDateTime verificationOtpExpiresAt;

    @Column(name = "verification_last_sent_at")
    private LocalDateTime verificationLastSentAt;

    @Min(0)
    @Max(5)
    @Column(name = "verification_attempts", nullable = false)
    private int verificationAttempts;

    @Column(name = "verification_send_window_started_at")
    private LocalDateTime verificationSendWindowStartedAt;

    @Min(0)
    @Column(name = "verification_send_count", nullable = false)
    private int verificationSendCount;
}
