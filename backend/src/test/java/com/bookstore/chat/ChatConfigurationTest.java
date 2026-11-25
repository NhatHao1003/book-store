package com.bookstore.chat;

import com.google.genai.Client;
import org.junit.jupiter.api.Test;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.google.genai.common.GoogleGenAiThinkingLevel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

class ChatConfigurationTest {
    @Test
    void chatUsesLowThinkingForLatency() {
        var properties = new ChatConfiguration.Properties(
                true, "test-key", "gemini-3.8-flash", 10, 60, 20);
        var model = new ChatConfiguration().googleGenAiChatModel(mock(Client.class), properties);
        var options = (GoogleGenAiChatOptions) model.getDefaultOptions();

        assertEquals(GoogleGenAiThinkingLevel.LOW, options.getThinkingLevel());
        assertEquals("gemini-3.8-flash", options.getModel());
    }
}
