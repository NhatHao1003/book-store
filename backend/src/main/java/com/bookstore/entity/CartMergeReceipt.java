package com.bookstore.entity;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "cart_merge_receipts")
public class CartMergeReceipt {
    @Id
    @Column(name = "merge_key", length = 36)
    public String mergeKey;

    @Column(name = "account_id", nullable = false)
    public Long accountId;

    @Column(name = "request_hash", nullable = false, length = 64)
    public String requestHash;

    @Lob
    @Column(name = "result", nullable = false, columnDefinition = "longtext")
    public String result;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt;
}
