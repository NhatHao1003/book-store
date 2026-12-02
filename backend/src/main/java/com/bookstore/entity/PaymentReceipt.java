package com.bookstore.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "payment_receipts")
@Getter
@Setter
public class PaymentReceipt {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotNull
    @Positive
    @Column(name = "provider_transaction_id", unique = true, nullable = false)
    private Long providerTransactionId;

    @Column(name = "order_id")
    private Long orderId;

    @Size(max = 255)
    @Column(name = "payment_code", length = 255)
    private String paymentCode;

    @Size(max = 100)
    @Column(name = "account_number", length = 100)
    private String accountNumber;

    @Size(max = 100)
    @Column(length = 100)
    private String gateway;

    @Size(max = 8)
    @Column(name = "transfer_type", length = 8)
    private String transferType;

    @NotNull
    @DecimalMin("0.00")
    @Column(precision = 15, scale = 2)
    private BigDecimal amount;

    @Size(max = 255)
    @Column(name = "reference_code", length = 255)
    private String referenceCode;

    @NotNull
    @Column(name = "received_at", nullable = false)
    private LocalDateTime receivedAt;

    @NotBlank
    @Size(max = 32)
    @Column(name = "processing_status", length = 32, nullable = false)
    private String processingStatus;

    @Size(max = 255)
    @Column(length = 255)
    private String reason;
}
