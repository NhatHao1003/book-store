package com.bookstore.search;

import com.bookstore.dto.ApiDtos.BookResponse;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HybridSearchRankerTest {
    static BookResponse book(int id, String title, String description) {
        return new BookResponse(id, title, "Tác giả", "Nhà xuất bản", "Kỹ năng", 1,
                new BigDecimal("100000"), new BigDecimal("120000"), 5, "", new BigDecimal("4.5"),
                description, false, false);
    }

    @Test
    void findsMeaningWithoutLiteralTitleMatchAndExcludesUnrelatedBooks() {
        var habits = book(1, "Thói quen xanh", "Bớt trì hoãn, làm việc đều đặn mỗi ngày.");
        var cooking = book(2, "Bếp nhà", "Nấu ăn gia đình.");
        var result = HybridSearchRanker.rank("tôi muốn bớt trì hoãn", List.of(habits, cooking),
                Map.of(1, new float[]{1, 0}, 2, new float[]{0, 1}), new float[]{1, 0}, 0.55);
        assertEquals(List.of(habits), result);
    }

    @Test
    void exactTitleRemainsFirstEvenWhenItsSemanticScoreIsLow() {
        var exact = book(2, "Đắc Nhân Tâm", "Giao tiếp.");
        var related = book(1, "Kỹ năng giao tiếp", "Ứng xử trong cuộc sống.");
        var result = HybridSearchRanker.rank("dac   nhan tam", List.of(related, exact),
                Map.of(1, new float[]{1, 0}, 2, new float[]{0, 1}), new float[]{1, 0}, 0.55);
        assertEquals(List.of(exact, related), result);
    }

    @Test
    void deduplicatesBooksFoundByBothBranchesAndKeepsStableTieOrder() {
        var first = book(1, "Thói quen 1", "");
        var second = book(2, "Thói quen 2", "");
        var result = HybridSearchRanker.rank("thoi quen", List.of(second, first),
                Map.of(1, new float[]{2, 0}, 2, new float[]{1, 0}), new float[]{3, 0}, 0.55);
        assertEquals(List.of(first, second), result);
    }

    @Test
    void cosineWorksWithUnnormalizedVectorsAndRejectsMixedDimensions() {
        assertEquals(1, HybridSearchRanker.cosine(new float[]{2, 0}, new float[]{3, 0}), 0.000001);
        assertEquals(0, HybridSearchRanker.cosine(new float[]{1, 0}, new float[]{0, 1}), 0.000001);
        assertThrows(IllegalArgumentException.class,
                () -> HybridSearchRanker.cosine(new float[]{1}, new float[]{1, 0}));
    }
}
