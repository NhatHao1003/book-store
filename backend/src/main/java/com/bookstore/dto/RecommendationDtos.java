package com.bookstore.dto;

import java.util.List;

public final class RecommendationDtos {
    private RecommendationDtos() {
    }

    public enum RecommendationMode { PERSONALIZED, DISCOVERY }

    public record RecommendedBook(ApiDtos.BookResponse book, String reason) {
    }

    public record RecommendationResponse(RecommendationMode mode, List<RecommendedBook> items) {
    }
}
