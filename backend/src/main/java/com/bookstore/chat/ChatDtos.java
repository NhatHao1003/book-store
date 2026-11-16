package com.bookstore.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/**
 * DTO cho tính năng AI Chat.
 * - ChatRequest: nhận message từ client, validate ngay ở controller.
 * - ChatResponse: trả về messageId (server tạo), lời tư vấn, và danh sách card sách thật.
 * - ToolBookResponse: DTO rút gọn gửi cho model, không chứa ảnh/base64.
 */
public final class ChatDtos {
    private ChatDtos() {}

    // Client chỉ gửi message text, không gửi role/system prompt/tools.
    public record ChatRequest(
            @NotBlank(message = "Vui lòng nhập nội dung tin nhắn.")
            @Size(max = 500, message = "Tin nhắn tối đa 500 ký tự.")
            String message) {}

    // Server trả lời: messageId để frontend gắn tracking, message là lời AI,
    // books là danh sách sách thật đã qua kiểm tra ACTIVE/còn hàng.
    public record ChatResponse(
            String messageId,
            String message,
            List<com.bookstore.dto.ApiDtos.BookResponse> books) {}

    // DTO rút gọn cho tool → model: chỉ thông tin model cần để tư vấn.
    // Mô tả cắt ≤800 ký tự để không phình context window.
    public record ToolBookResponse(
            Integer id,
            String title,
            String author,
            String category,
            BigDecimal price,
            boolean inStock,
            String description) {

        /** Tạo từ BookResponse thật, cắt mô tả cho vừa context. */
        public static ToolBookResponse from(com.bookstore.dto.ApiDtos.BookResponse book) {
            String desc = book.description();
            if (desc != null && desc.length() > 800) {
                desc = desc.substring(0, 800) + "…";
            }
            return new ToolBookResponse(
                    book.id(), book.title(), book.author(), book.category(),
                    book.price(), book.stock() > 0, desc);
        }
    }
}
