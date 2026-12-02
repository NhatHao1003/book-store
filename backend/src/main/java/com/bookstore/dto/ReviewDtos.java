package com.bookstore.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

public final class ReviewDtos {
    private ReviewDtos() {}
    public record Create(@NotNull @DecimalMin("1") @DecimalMax("5") @Digits(integer = 1, fraction = 0) BigDecimal rating,
                         @NotBlank @Size(max = 2000) String comment) {}
    public record Update(@NotNull @DecimalMin("1") @DecimalMax("5") @Digits(integer = 1, fraction = 0) BigDecimal rating,
                         @NotBlank @Size(max = 2000) String comment, @NotNull @Min(0) Long version) {}
    public record Moderation(@NotBlank @Pattern(regexp = "VISIBLE|HIDDEN") String status,
                             @NotBlank @Size(max = 500) String reason, @NotNull @Min(0) Long version) {}
    public record Item(Long id, String displayName, int rating, String comment, boolean verifiedPurchase,
                       LocalDateTime createdAt, LocalDateTime updatedAt) {}
    public record Mine(Long id, String displayName, int rating, String comment, boolean verifiedPurchase,
                       LocalDateTime createdAt, LocalDateTime updatedAt, String status, Long version) {}
    public record AdminItem(Long id, Long bookId, String bookTitle, String displayName, int rating,
                            String comment, String status, String moderationReason, Long version) {}
    public record Summary(BigDecimal averageRating, long reviewCount, Map<Integer, Long> starCounts) {}
    public record Page(List<Item> items, int page, int size, long totalElements, int totalPages, Summary summary) {}
    public record AdminPage(List<AdminItem> items, int page, int size, long totalElements, int totalPages) {}
}
