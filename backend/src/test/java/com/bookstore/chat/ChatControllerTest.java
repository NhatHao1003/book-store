package com.bookstore.chat;

import com.bookstore.CommerceApiTest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Kiểm thử MockMvc cho ChatController (Mock ChatService, không gọi mạng Gemini):
 * 1. Thiếu header X-Requested-With -> 403 Forbidden.
 * 2. Message rỗng -> 400 VALIDATION_ERROR.
 * 3. Message quá 500 ký tự -> 400 VALIDATION_ERROR.
 * 4. Request hợp lệ -> 200 OK trả đúng JSON contract.
 */
@SpringBootTest(properties = {
        "spring.config.import=", "spring.datasource.url=jdbc:h2:mem:ecobook_chat_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=", "ADMIN_PASSWORD=", "app.search.semantic.enabled=false", "app.ai.chat.enabled=false"})
@AutoConfigureMockMvc
@ContextConfiguration(initializers = CommerceApiTest.TestDatabaseGuard.class)
class ChatControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ChatService chatService;

    @Test
    @DisplayName("Từ chối khi thiếu header X-Requested-With")
    void shouldRejectWhenMissingCustomHeader() throws Exception {
        var req = new ChatDtos.ChatRequest("Tìm sách kinh tế");

        mockMvc.perform(post("/api/ai/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("REQUEST_HEADER_REQUIRED"));
    }

    @Test
    @DisplayName("Từ chối khi message bị để trống")
    void shouldRejectEmptyMessage() throws Exception {
        var req = new ChatDtos.ChatRequest("   ");

        mockMvc.perform(post("/api/ai/chat")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("Từ chối khi message vượt quá 500 ký tự")
    void shouldRejectTooLongMessage() throws Exception {
        String longText = "a".repeat(501);
        var req = new ChatDtos.ChatRequest(longText);

        mockMvc.perform(post("/api/ai/chat")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    @DisplayName("Chấp nhận tin nhắn hợp lệ và trả về 200 OK với response đầy đủ")
    void shouldAcceptValidMessage() throws Exception {
        var req = new ChatDtos.ChatRequest("Gợi ý cho tôi sách quản lý tài chính");
        var res = new ChatDtos.ChatResponse("msg-123", "Bạn có thể tham khảo Tâm Lý Học Về Tiền", List.of());

        when(chatService.chat(any(), any(), any(), any(), any())).thenReturn(res);

        mockMvc.perform(post("/api/ai/chat")
                        .header("X-Requested-With", "XMLHttpRequest")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messageId").value("msg-123"))
                .andExpect(jsonPath("$.message").value("Bạn có thể tham khảo Tâm Lý Học Về Tiền"))
                .andExpect(jsonPath("$.books").isArray());
    }
}
