package com.bookstore.entity;

import jakarta.persistence.*;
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

    @Column(name = "full_name", length = 150)
    private String fullName;

    @Column(unique = true)
    private String email;

    private String phone;

    @Column(length = 1000)
    private String address;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(length = 32)
    private String role;

    @Column(length = 32)
    private String status;

    @Column(name = "token_version")
    private long tokenVersion;
}
