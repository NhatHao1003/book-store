package com.bookstore.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

@Entity
@Table(name = "promotions")
public class Promotion {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(unique = true, length = 50)
    public String code;

    public String name;

    @Column(name = "discount_type", length = 32)
    public String discountType;

    @Column(name = "discount_value", precision = 15, scale = 2)
    public BigDecimal discountValue;

    @Column(name = "max_discount_amount", precision = 15, scale = 2)
    public BigDecimal maxDiscountAmount;

    @Column(name = "min_order_value", precision = 15, scale = 2)
    public BigDecimal minOrderValue;

    @Column(name = "usage_limit")
    public int usageLimit;

    @Column(name = "used_count")
    public int usedCount;

    @Column(name = "start_at")
    public Instant startAt;

    @Column(name = "end_at")
    public Instant endAt;

    public boolean active;
}
