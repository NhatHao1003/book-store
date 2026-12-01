package com.bookstore.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.Instant;

@Entity
@Table(name = "book_reviews", uniqueConstraints = @UniqueConstraint(name = "uk_book_review_owner", columnNames = {"book_id", "account_id"}))
@Getter
@Setter
public class BookReview {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "book_id", nullable = false)
    private Integer bookId;
    @Column(name = "account_id", nullable = false)
    private Long accountId;
    @Column(nullable = false)
    private int rating;
    @Column(nullable = false, length = 2000)
    private String comment;
    @Column(nullable = false, length = 20)
    private String status = "VISIBLE";
    @Column(name = "moderation_reason", length = 500)
    private String moderationReason;
    @Column(name = "moderated_by")
    private Long moderatedBy;
    @Column(name = "moderated_at")
    private Instant moderatedAt;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
    @Version
    private Long version;
}
