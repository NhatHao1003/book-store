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

    static BookResponse inCategory(BookResponse book, String category) {
        return new BookResponse(book.id(), book.title(), book.author(), book.publisher(), category, book.categoryId(),
                book.price(), book.originalPrice(), book.stock(), book.coverUrl(), book.rating(),
                book.description(), book.bestseller(), book.newRelease());
    }

    @Test
    void categoryDoesNotInventKeywordMatchesWhenNoVectorsQualify() {
        var economics = inCategory(book(6, "Tư Bản Thế Kỷ 21", ""), "Kinh Doanh & Khởi Nghiệp");
        var fiction = inCategory(book(22, "Harry Potter", ""), "Văn Học & Tiểu Thuyết");
        for (String query : List.of("kinh tế", "kinh te", "sách về kinh tế")) {
            assertTrue(HybridSearchRanker.rank(query, List.of(fiction, economics), Map.of()).isEmpty());
        }
        assertTrue(HybridSearchRanker.rank("kinh tế lượng chuyên sâu", List.of(economics), Map.of()).isEmpty());
        assertTrue(HybridSearchRanker.rank("y học", List.of(economics, fiction), Map.of()).isEmpty());
    }

    @Test
    void findsMeaningWithoutLiteralTitleMatchAndExcludesUnrelatedBooks() {
        var habits = book(1, "Thói quen xanh", "Bớt trì hoãn, làm việc đều đặn mỗi ngày.");
        var cooking = book(2, "Bếp nhà", "Nấu ăn gia đình.");
        var result = HybridSearchRanker.rank("tôi muốn bớt trì hoãn", List.of(habits, cooking),
                Map.of(1, 0.9));
        assertEquals(List.of(habits), result);
    }

    @Test
    void exactTitleRemainsFirstEvenWhenItsSemanticScoreIsLow() {
        var exact = book(2, "Đắc Nhân Tâm", "Giao tiếp.");
        var related = book(1, "Kỹ năng giao tiếp", "Ứng xử trong cuộc sống.");
        var result = HybridSearchRanker.rank("dac   nhan tam", List.of(related, exact),
                Map.of(1, 0.9));
        assertEquals(List.of(exact, related), result);
    }

    @Test
    void deduplicatesBooksFoundByBothBranchesAndKeepsStableTieOrder() {
        var first = book(1, "Thói quen 1", "");
        var second = book(2, "Thói quen 2", "");
        var result = HybridSearchRanker.rank("thoi quen", List.of(second, first),
                Map.of(1, 0.9, 2, 0.9));
        assertEquals(List.of(first, second), result);
    }
}
