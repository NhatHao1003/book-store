package com.bookstore.chat;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Controller tiếp nhận yêu cầu chat tư vấn sách từ người dùng:
 * - Endpoint: POST /api/ai/chat
 * - Nhận payload: { "message": "Nội dung câu hỏi" }
 * - Validate: @Valid @RequestBody (message không trống, tối đa 500 ký tự)
 * - Yêu cầu header X-Requested-With: XMLHttpRequest (đã được WriteRequestFilter kiểm tra)
 */
@RestController
@RequestMapping("/api/ai")
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping("/chat")
    public ResponseEntity<ChatDtos.ChatResponse> chat(
            @Valid @RequestBody ChatDtos.ChatRequest request,
            HttpSession session,
            Authentication auth,
            HttpServletRequest httpRequest, HttpServletResponse httpResponse) {

        ChatDtos.ChatResponse response = chatService.chat(request, session, auth, httpRequest, httpResponse);
        return ResponseEntity.ok(response);
    }
}
