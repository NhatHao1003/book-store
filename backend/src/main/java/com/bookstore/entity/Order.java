package com.bookstore.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

@Entity
@Table(name = "orders", uniqueConstraints = @UniqueConstraint(columnNames = {"account_id", "request_key"}))
public class Order {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(unique = true, length = 40)
    public String code;

    @Column(name = "account_id")
    public Long accountId;

    @Column(name = "request_key", length = 80)
    public String requestKey;

    @Column(name = "receiver_name", length = 150)
    public String receiverName;

    @Column(name = "receiver_phone")
    public String receiverPhone;

    public String email;

    @Column(name = "shipping_address", length = 1000)
    public String shippingAddress;

    @Column(length = 500)
    public String note;

    @Column(precision = 15, scale = 2)
    public BigDecimal subtotal;

    @Column(name = "discount_amount", precision = 15, scale = 2)
    public BigDecimal discountAmount;

    @Column(name = "shipping_fee", precision = 15, scale = 2)
    public BigDecimal shippingFee;

    @Column(precision = 15, scale = 2)
    public BigDecimal total;

    @Column(name = "promotion_code", length = 50)
    public String promotionCode;

    @Column(length = 32)
    public String status;

    @Column(name = "payment_method", length = 32)
    public String paymentMethod;

    @Column(name = "payment_status", length = 32)
    public String paymentStatus;

    @Column(name = "created_at")
    public Instant createdAt;

    @Column(name = "paid_at")
    public Instant paidAt;

    @Column(name = "completed_at")
    public Instant completedAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL)
    @OrderBy("id")
    public List<OrderItem> items = new ArrayList<>();
}
