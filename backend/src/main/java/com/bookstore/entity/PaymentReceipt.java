package com.bookstore.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "payment_receipts")
public class PaymentReceipt {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "provider_transaction_id", unique = true, nullable = false)
    public Long providerTransactionId;

    @Column(name = "order_id")
    public Long orderId;

    @Column(name = "payment_code", length = 255)
    public String paymentCode;

    @Column(name = "account_number", length = 100)
    public String accountNumber;

    @Column(length = 100)
    public String gateway;

    @Column(name = "transfer_type", length = 8)
    public String transferType;

    @Column(precision = 15, scale = 2)
    public BigDecimal amount;

    @Column(name = "reference_code", length = 255)
    public String referenceCode;

    @Column(name = "received_at", nullable = false)
    public Instant receivedAt;

    @Column(name = "processing_status", length = 32, nullable = false)
    public String processingStatus;

    @Column(length = 255)
    public String reason;
}
