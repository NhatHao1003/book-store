package com.bookstore.chat;

import com.bookstore.dto.ApiDtos.BookResponse;
import com.bookstore.search.SearchDtos.BookFilters;
import com.bookstore.search.SearchDtos.SemanticQuery;
import com.bookstore.search.SemanticSearchService;
import com.bookstore.service.BookService;

import java.math.BigDecimal;
import java.util.*;

/**
 * Hai tool chỉ đọc, object mới mỗi request (không singleton vì giữ state request).
 *
 * Luồng: Model gọi searchBooks/getBookDetail → backend thực thi trên service Java thật
 *        → trả ToolBookResponse cho model diễn giải → model sinh câu tư vấn.
 *
 * Bộ đếm toolCallCount giới hạn tối đa 3 lần gọi tool/request.
 * Vượt giới hạn ném ToolCallLimitException để dừng vòng tool, không trả chuỗi text.
 */
public class BookTools {
    private final SemanticSearchService semanticSearch;
    private final BookService bookService;

    /** ID sách đã được tool trả về trong request này, giữ thứ tự. */
    private final LinkedHashSet<Integer> mentionedBookIds = new LinkedHashSet<>();

    /** Đếm số lần gọi tool trong request hiện tại. */
    private int toolCallCount = 0;
    private static final int MAX_TOOL_CALLS = 3;

    public BookTools(SemanticSearchService semanticSearch, BookService bookService) {
        this.semanticSearch = semanticSearch;
        this.bookService = bookService;
    }

    /**
     * Tool 1: Tìm sách theo nhu cầu và ngân sách.
     *
     * Model gọi khi khách hỏi "tìm sách về X" hoặc "sách dưới Y nghìn".
     * - query: nhu cầu bằng ngôn ngữ tự nhiên (VD: "quản lý tiền cho người mới")
     * - maxPrice: ngân sách tối đa (nullable, VD: 200000)
     * Trả tối đa 5 sách ACTIVE, còn hàng, phù hợp nhất từ catalog thật.
     */
    @org.springframework.ai.tool.annotation.Tool(
            description = "Tìm tối đa 5 sách đang bán, còn hàng theo nhu cầu và ngân sách. " +
                    "Gọi khi khách hỏi gợi ý sách, tìm sách theo chủ đề hoặc giá.")
    public List<ChatDtos.ToolBookResponse> searchBooks(String query, BigDecimal maxPrice) {
        checkToolLimit();
        // inStock=true: chỉ sách còn hàng. maxPrice nullable = không giới hạn giá.
        var filters = new BookFilters(null, null, maxPrice, true);
        var result = semanticSearch.search(new SemanticQuery(query, filters, 5));
        // Ghi nhớ ID sách để ChatService đọc lại card sau khi model trả lời.
        result.items().forEach(b -> mentionedBookIds.add(b.id()));
        return result.items().stream().map(ChatDtos.ToolBookResponse::from).toList();
    }

    /**
     * Tool 2: Đọc chi tiết một cuốn sách theo ID.
     *
     * Model gọi khi khách hỏi thêm về giá/mô tả/tồn kho của sách cụ thể đã nhắc tới.
     * Chỉ sách ACTIVE mới trả được; sách ẩn/xóa trả thông báo "không khả dụng".
     */
    @org.springframework.ai.tool.annotation.Tool(
            description = "Đọc chi tiết một cuốn sách theo ID. " +
                    "Gọi khi khách hỏi giá, tồn kho, mô tả hoặc so sánh sách đã được nhắc tới.")
    public ChatDtos.ToolBookResponse getBookDetail(Integer bookId) {
        checkToolLimit();
        BookResponse book = bookService.detail(bookId);
        mentionedBookIds.add(book.id());
        return ChatDtos.ToolBookResponse.from(book);
    }

    /** Trả các ID sách đã được tool cung cấp trong request, tối đa 5 cuốn đầu. */
    public List<Integer> getMentionedBookIds() {
        return mentionedBookIds.stream().limit(5).toList();
    }

    /** Ném exception khi vượt giới hạn tool call, buộc dừng vòng gọi tool. */
    private void checkToolLimit() {
        if (++toolCallCount > MAX_TOOL_CALLS) {
            throw new ToolCallLimitException();
        }
    }

    /** Exception dùng để dừng vòng tool calling khi vượt ngân sách 3 lần. */
    public static class ToolCallLimitException extends RuntimeException {
        public ToolCallLimitException() {
            super("Đã vượt giới hạn số lần gọi công cụ cho mỗi tin nhắn.");
        }
    }
}
