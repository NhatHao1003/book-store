package com.bookstore.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

@Entity
@Table(name = "orders", uniqueConstraints = @UniqueConstraint(columnNames = {"account_id", "request_key"}))
@Getter
@Setter
public class Order {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, length = 40)
    private String code;

    @Column(name = "account_id")
    private Long accountId;

    @Column(name = "request_key", length = 80)
    private String requestKey;

    @Column(name = "receiver_name", length = 150)
    private String receiverName;

    @Column(name = "receiver_phone")
    private String receiverPhone;

    private String email;

    @Column(name = "shipping_address", length = 1000)
    private String shippingAddress;

    @Column(length = 500)
    private String note;

    @Column(precision = 15, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "discount_amount", precision = 15, scale = 2)
    private BigDecimal discountAmount;

    @Column(name = "shipping_fee", precision = 15, scale = 2)
    private BigDecimal shippingFee;

    @Column(precision = 15, scale = 2)
    private BigDecimal total;

    @Column(name = "promotion_code", length = 50)
    private String promotionCode;

    @Column(length = 32)
    private String status;

    @Column(name = "payment_method", length = 32)
    private String paymentMethod;

    @Column(name = "payment_status", length = 32)
    private String paymentStatus;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL)
    @OrderBy("id")
    private List<OrderItem> items = new ArrayList<>();
}
