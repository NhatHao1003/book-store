package com.bookstore.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDateTime;

@Entity
@Table(name = "book_reviews", uniqueConstraints = @UniqueConstraint(name = "uk_book_review_owner", columnNames = {"book_id", "account_id"}))
@Getter
@Setter
public class BookReview {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @NotNull
    @Positive
    @Column(name = "book_id", nullable = false)
    private Long bookId;
    @NotNull
    @Positive
    @Column(name = "account_id", nullable = false)
    private Long accountId;
    @Min(1)
    @Max(5)
    @Column(nullable = false)
    private int rating;
    @NotBlank
    @Size(max = 2000)
    @Column(nullable = false, length = 2000)
    private String comment;
    @NotBlank
    @Size(max = 20)
    @Column(nullable = false, length = 20)
    private String status = "VISIBLE";
    @Size(max = 500)
    @Column(name = "moderation_reason", length = 500)
    private String moderationReason;
    @Column(name = "moderated_by")
    private Long moderatedBy;
    @Column(name = "moderated_at")
    private LocalDateTime moderatedAt;
    @NotNull
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
    @NotNull
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
    @Version
    private Long version;
}
