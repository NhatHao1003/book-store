package com.bookstore.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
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
    @Column(unique = true)
    private String email;

    @Size(max = 20)
    private String phone;

    @Size(max = 1000)
    @Column(length = 1000)
    private String address;

    @NotBlank
    @Size(max = 255)
    @Column(name = "password_hash")
    private String passwordHash;

    @NotBlank
    @Size(max = 32)
    @Column(length = 32)
    private String role;

    @NotBlank
    @Size(max = 32)
    @Column(length = 32)
    private String status;

    @Min(0)
    @Column(name = "token_version")
    private long tokenVersion;
}
