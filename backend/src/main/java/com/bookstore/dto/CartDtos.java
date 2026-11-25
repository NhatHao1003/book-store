package com.bookstore.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

import com.bookstore.dto.ApiDtos.CartResponse;

public final class CartDtos {
    private CartDtos() {
    }

    public record Item(@NotNull @Min(1) Integer bookId, @Min(1) @Max(999) int quantity) {
    }

    public record Preview(@NotNull @Size(max = 100) List<@NotNull @Valid Item> items) {
    }

    public record GuestAdd(@NotNull @Size(max = 100) List<@NotNull @Valid Item> items,
                           @NotNull @Min(1) Integer bookId, @Min(1) @Max(999) int quantity) {
    }

    public record Merge(
            @NotBlank @Pattern(regexp = "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}") String mergeKey,
            @NotNull @Size(max = 100) List<@NotNull @Valid Item> items) {
    }

    public record SkippedItem(Integer bookId, String title, int guestQuantity, String reason) {
    }

    public record MergeSummary(int mergedBookCount, List<SkippedItem> skippedItems) {
    }

    public record MergeResponse(CartResponse cart, String mergeKey, int mergedBookCount,
                                List<SkippedItem> skippedItems) {
    }
}
