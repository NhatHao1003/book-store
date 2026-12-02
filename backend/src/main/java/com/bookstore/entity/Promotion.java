package com.bookstore.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Entity
@Table(name = "promotions")
@Getter
@Setter
public class Promotion {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    @Size(max = 50)
    @Column(unique = true, length = 50)
    private String code;

    @NotBlank
    @Size(max = 255)
    private String name;

    @NotBlank
    @Size(max = 32)
    @Column(name = "discount_type", length = 32)
    private String discountType;

    @NotNull
    @DecimalMin("0.00")
    @Column(name = "discount_value", precision = 15, scale = 2)
    private BigDecimal discountValue;

    @DecimalMin("0.00")
    @Column(name = "max_discount_amount", precision = 15, scale = 2)
    private BigDecimal maxDiscountAmount;

    @DecimalMin("0.00")
    @Column(name = "min_order_value", precision = 15, scale = 2)
    private BigDecimal minOrderValue;

    @Min(0)
    @Column(name = "usage_limit")
    private int usageLimit;

    @Min(0)
    @Column(name = "used_count")
    private int usedCount;

    @Column(name = "start_at")
    private LocalDateTime startAt;

    @Column(name = "end_at")
    private LocalDateTime endAt;

    private boolean active;
}
