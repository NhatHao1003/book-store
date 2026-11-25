package com.bookstore.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "book_reviews", uniqueConstraints = @UniqueConstraint(name = "uk_book_review_owner", columnNames = {"book_id", "account_id"}))
public class BookReview {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(name = "book_id", nullable = false)
    public Integer bookId;
    @Column(name = "account_id", nullable = false)
    public Long accountId;
    @Column(nullable = false)
    public int rating;
    @Column(nullable = false, length = 2000)
    public String comment;
    @Column(nullable = false, length = 20)
    public String status = "VISIBLE";
    @Column(name = "moderation_reason", length = 500)
    public String moderationReason;
    @Column(name = "moderated_by")
    public Long moderatedBy;
    @Column(name = "moderated_at")
    public Instant moderatedAt;
    @Column(name = "created_at", nullable = false)
    public Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    public Instant updatedAt;
    @Version
    public Long version;
}
