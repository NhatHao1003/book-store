package com.bookstore.chat;

import com.bookstore.exception.BusinessException;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.repository.BookRepository;
import com.bookstore.search.SemanticSearchService;
import com.bookstore.service.BookService;
import com.bookstore.tracking.*;
import org.junit.jupiter.api.*;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class ChatTrackingTest {
    ChatClient client;
    TrackingService tracking;
    ChatRateLimiter limiter;
    ChatService service;
    MockHttpSession session;
    MockHttpServletRequest request;
    MockHttpServletResponse response;

    @BeforeEach @SuppressWarnings("unchecked") void setup() {
        client = mock(ChatClient.class, RETURNS_DEEP_STUBS);
        tracking = mock(TrackingService.class);
        limiter = mock(ChatRateLimiter.class);
        var clients = (ObjectProvider<ChatClient>) mock(ObjectProvider.class);
        var memories = (ObjectProvider<ChatMemory>) mock(ObjectProvider.class);
        when(clients.getIfAvailable()).thenReturn(client);
        when(tracking.enabled()).thenReturn(true);
        service = new ChatService(clients, memories, mock(SemanticSearchService.class), mock(BookService.class),
                mock(BookRepository.class), mock(CatalogMapper.class), limiter,
                new ChatConfiguration.Properties(true, "", "test", 10, 15, 20),
                mock(PlatformTransactionManager.class), tracking, new VisitorIdentity(false),
                mock(com.bookstore.ai.AiStatusService.class));
        session = new MockHttpSession();
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
    }

    @Test void acceptedChatUsesServerIdentityAndDoesNotTrackToolSearches() {
        var auth = new UsernamePasswordAuthenticationToken(42L, null, List.of());
        service.chat(new ChatDtos.ChatRequest("Tư vấn sách"), session, auth, request, response);
        var context = org.mockito.ArgumentCaptor.forClass(TrackingDtos.Context.class);
        verify(tracking).recordServer(eq(ActivityEventType.CHAT_MESSAGE), context.capture(), isNull(), isNull());
        assertEquals(42L, context.getValue().accountId());
        assertTrue(VisitorIdentity.isUuid(context.getValue().visitorId()));
        assertNotNull(response.getCookie("visitor_id"));
        verify(tracking).enabled();
        verifyNoMoreInteractions(tracking);
    }

    @Test void providerFailureStillCountsAcceptedMessage() {
        when(client.prompt()).thenThrow(new RuntimeException("provider unavailable"));
        assertThrows(BusinessException.class, () -> service.chat(new ChatDtos.ChatRequest("Sách"), session, null, request, response));
        verify(tracking).recordServer(eq(ActivityEventType.CHAT_MESSAGE), any(), isNull(), isNull());
    }

    @Test void quotaRejectionDoesNotTrack() {
        doThrow(new BusinessException(429, "CHAT_RATE_LIMIT", "limit")).when(limiter).checkLimit(anyString());
        assertThrows(BusinessException.class, () -> service.chat(new ChatDtos.ChatRequest("Sách"), session, null, request, response));
        verifyNoInteractions(tracking);
    }

    @Test void disabledTrackingDoesNotCreateVisitorAndTrackingFailureDoesNotBreakChat() {
        when(tracking.enabled()).thenReturn(false);
        service.chat(new ChatDtos.ChatRequest("Sách"), session, null, request, response);
        assertNull(response.getCookie("visitor_id"));
        verify(tracking, never()).recordServer(any(), any(), any(), any());
        when(tracking.enabled()).thenReturn(true);
        doThrow(new RuntimeException("DB unavailable")).when(tracking).recordServer(any(), any(), any(), any());
        assertDoesNotThrow(() -> service.chat(new ChatDtos.ChatRequest("Sách"), session, null, request, response));
    }

    @Test void busyConversationDoesNotCountSecondRequest() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(client.prompt()).thenAnswer(invocation -> {
            entered.countDown();
            if (!release.await(5, TimeUnit.SECONDS)) throw new IllegalStateException("timeout");
            throw new RuntimeException("provider failure");
        });
        var executor = Executors.newSingleThreadExecutor();
        try {
            var first = executor.submit(() -> assertThrows(BusinessException.class,
                    () -> service.chat(new ChatDtos.ChatRequest("Sách"), session, null, request, response)));
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            var busy = assertThrows(BusinessException.class, () -> service.chat(new ChatDtos.ChatRequest("Sách nữa"),
                    session, null, request, new MockHttpServletResponse()));
            assertEquals("CHAT_BUSY", busy.code);
            verify(tracking, times(1)).recordServer(eq(ActivityEventType.CHAT_MESSAGE), any(), isNull(), isNull());
            release.countDown();
            first.get(5, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }
}
