package com.bookstore.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "cart_merge_receipts")
@Getter
@Setter
public class CartMergeReceipt {
    @Id
    @NotBlank
    @Size(max = 36)
    @Column(name = "merge_key", length = 36)
    private String mergeKey;

    @NotNull
    @Positive
    @Column(name = "account_id", nullable = false)
    private Long accountId;

    @NotBlank
    @Size(max = 64)
    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Lob
    @NotBlank
    @Column(name = "result", nullable = false, columnDefinition = "longtext")
    private String result;

    @NotNull
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
