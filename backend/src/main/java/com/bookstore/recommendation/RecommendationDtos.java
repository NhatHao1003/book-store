package com.bookstore.recommendation;

import com.bookstore.dto.ApiDtos;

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
