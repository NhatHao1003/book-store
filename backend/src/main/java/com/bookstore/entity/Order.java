package com.bookstore.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Entity
@Table(name = "orders", uniqueConstraints = @UniqueConstraint(columnNames = {"account_id", "request_key"}))
@Getter
@Setter
public class Order {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    @Size(max = 40)
    @Column(unique = true, length = 40)
    private String code;

    @NotNull
    @Positive
    @Column(name = "account_id")
    private Long accountId;

    @Size(max = 80)
    @Column(name = "request_key", length = 80)
    private String requestKey;

    @NotBlank
    @Size(max = 150)
    @Column(name = "receiver_name", length = 150)
    private String receiverName;

    @NotBlank
    @Size(max = 20)
    @Column(name = "receiver_phone")
    private String receiverPhone;

    @Email
    @Size(max = 255)
    private String email;

    @NotBlank
    @Size(max = 1000)
    @Column(name = "shipping_address", length = 1000)
    private String shippingAddress;

    @Size(max = 500)
    @Column(length = 500)
    private String note;

    @NotNull
    @DecimalMin("0.00")
    @Column(precision = 15, scale = 2)
    private BigDecimal subtotal;

    @NotNull
    @DecimalMin("0.00")
    @Column(name = "discount_amount", precision = 15, scale = 2)
    private BigDecimal discountAmount;

    @NotNull
    @DecimalMin("0.00")
    @Column(name = "shipping_fee", precision = 15, scale = 2)
    private BigDecimal shippingFee;

    @NotNull
    @DecimalMin("0.00")
    @Column(precision = 15, scale = 2)
    private BigDecimal total;

    @Size(max = 50)
    @Column(name = "promotion_code", length = 50)
    private String promotionCode;

    @NotBlank
    @Size(max = 32)
    @Column(length = 32)
    private String status;

    @NotBlank
    @Size(max = 32)
    @Column(name = "payment_method", length = 32)
    private String paymentMethod;

    @NotBlank
    @Size(max = 32)
    @Column(name = "payment_status", length = 32)
    private String paymentStatus;

    @NotNull
    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL)
    @OrderBy("id")
    private List<OrderItem> items = new ArrayList<>();
}
