package com.bookstore.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "cart_merge_receipts")
@Getter
@Setter
public class CartMergeReceipt {
    @Id
    @Column(name = "merge_key", length = 36)
    private String mergeKey;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    @Column(name = "request_hash", nullable = false, length = 64)
    private String requestHash;

    @Lob
    @Column(name = "result", nullable = false, columnDefinition = "longtext")
    private String result;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
