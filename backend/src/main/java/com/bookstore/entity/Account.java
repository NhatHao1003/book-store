package com.bookstore.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

@Entity
@Table(name = "accounts")
public class Account {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "full_name", length = 150)
    public String fullName;

    @Column(unique = true)
    public String email;

    public String phone;

    @Column(length = 1000)
    public String address;

    @Column(name = "password_hash")
    public String passwordHash;

    @Column(length = 32)
    public String role;

    @Column(length = 32)
    public String status;

    @Column(name = "token_version")
    public long tokenVersion;
}
