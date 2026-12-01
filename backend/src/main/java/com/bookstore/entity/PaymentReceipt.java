package com.bookstore.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "payment_receipts")
@Getter
@Setter
public class PaymentReceipt {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "provider_transaction_id", unique = true, nullable = false)
    private Long providerTransactionId;

    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "payment_code", length = 255)
    private String paymentCode;

    @Column(name = "account_number", length = 100)
    private String accountNumber;

    @Column(length = 100)
    private String gateway;

    @Column(name = "transfer_type", length = 8)
    private String transferType;

    @Column(precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "reference_code", length = 255)
    private String referenceCode;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    @Column(name = "processing_status", length = 32, nullable = false)
    private String processingStatus;

    @Column(length = 255)
    private String reason;
}
