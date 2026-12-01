package com.bookstore.chat;

import com.bookstore.dto.ApiDtos.BookResponse;
import com.bookstore.entity.Book;
import com.bookstore.exception.BusinessException;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.repository.BookRepository;
import com.bookstore.search.SemanticSearchService;
import com.bookstore.service.BookService;
import com.bookstore.tracking.ActivityEventType;
import com.bookstore.tracking.TrackingService;
import com.bookstore.tracking.VisitorIdentity;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Service điều phối hội thoại AI Chat:
 * - Kiểm tra cờ bật/tắt và tính khả dụng của ChatClient.
 * - Quản lý conversationId và xác thực owner (khách ẩn danh vs tài khoản đăng
 * nhập) trong session.
 * - Kiểm tra rate limit (tối đa 20 lượt / 10 phút).
 * - Sử dụng lock riêng theo từng conversation (tránh xử lý đồng thời, không
 * khóa HttpSession).
 * - Quản lý memory: tạo snapshot trước request và rollback nếu provider gặp sự
 * cố.
 * - Điều phối gọi Gemini ChatModel với BookTools.
 * - Đọc lại sách thật từ database bằng transaction ngắn độc lập sau khi model
 * trả lời.
 */
@Service
public class ChatService {
    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private static final String CONVERSATION_ID_ATTR = "ECOBOOK_CHAT_CONVERSATION_ID";
    private static final String CONVERSATION_OWNER_ATTR = "ECOBOOK_CHAT_OWNER";

    private final ChatClient chatClient;
    private final ChatMemory chatMemory;
    private final SemanticSearchService semanticSearch;
    private final BookService bookService;
    private final BookRepository bookRepository;
    private final CatalogMapper catalogMapper;
    private final ChatRateLimiter rateLimiter;
    private final ChatConfiguration.Properties properties;
    private final TransactionTemplate readTemplate;
    private final TrackingService tracking;
    private final VisitorIdentity visitors;
    private final com.bookstore.ai.AiStatusService aiStatus;

    // Quản lý lock riêng theo từng conversationId
    private final Map<String, ReentrantLock> conversationLocks = new ConcurrentHashMap<>();

    public ChatService(
            ObjectProvider<ChatClient> chatClients,
            ObjectProvider<ChatMemory> chatMemories,
            SemanticSearchService semanticSearch,
            BookService bookService,
            BookRepository bookRepository,
            CatalogMapper catalogMapper,
            ChatRateLimiter rateLimiter,
            ChatConfiguration.Properties properties,
            PlatformTransactionManager transactionManager,
            TrackingService tracking, VisitorIdentity visitors,
            com.bookstore.ai.AiStatusService aiStatus) {
        this.aiStatus = aiStatus;
        this.tracking = tracking;
        this.visitors = visitors;
        this.chatClient = chatClients.getIfAvailable();
        this.chatMemory = chatMemories.getIfAvailable();
        this.semanticSearch = semanticSearch;
        this.bookService = bookService;
        this.bookRepository = bookRepository;
        this.catalogMapper = catalogMapper;
        this.rateLimiter = rateLimiter;
        this.properties = properties;
        this.readTemplate = new TransactionTemplate(transactionManager);
        this.readTemplate.setReadOnly(true);
    }

    /**
     * Xử lý tin nhắn chat từ người dùng.
     */
    public ChatDtos.ChatResponse chat(
            ChatDtos.ChatRequest request,
            HttpSession session,
            Authentication auth,
            HttpServletRequest httpRequest, HttpServletResponse httpResponse) {

        // 1. Kiểm tra chat đã bật và ChatClient khả dụng
        if (!properties.enabled() || chatClient == null) {
            throw new BusinessException(503, "CHAT_DISABLED",
                    "Tính năng tư vấn AI chưa được bật hoặc chưa cấu hình API key.");
        }

        // 2. Kiểm tra rate limit theo session và IP
        String clientIp = extractClientIp(httpRequest);
        rateLimiter.checkLimit(session.getId());
        rateLimiter.checkLimit(clientIp);

        // 3. Xác định conversationId và kiểm tra owner (tránh lẫn lộn phiên giữa các
        // tài khoản)
        String conversationId = resolveConversationId(session, auth);

        // 4. Lấy lock của conversation; nếu đang bận thì trả 429 CHAT_BUSY
        ReentrantLock lock = conversationLocks.computeIfAbsent(conversationId, k -> new ReentrantLock());
        if (!lock.tryLock()) {
            throw new BusinessException(429, "CHAT_BUSY",
                    "Hội thoại đang xử lý một câu hỏi khác. Vui lòng chờ trong giây lát.");
        }

        try {
            // Count accepted requests, including provider failures; never store message
            // text.
            // Identity and persistence failures must not interrupt the chat flow.
            if (tracking.enabled()) {
                try {
                    tracking.recordServer(ActivityEventType.CHAT_MESSAGE,
                            visitors.resolve(httpRequest, httpResponse, auth), null, null);
                } catch (RuntimeException e) {
                    log.warn("Chat tracking skipped ({})", e.getClass().getSimpleName());
                }
            }

            // 5. Lưu snapshot bộ nhớ hội thoại để khôi phục nếu lời gọi model thất bại
            List<Message> memorySnapshot = chatMemory != null
                    ? new ArrayList<>(chatMemory.get(conversationId))
                    : List.of();

            BookTools bookTools = new BookTools(semanticSearch, bookService);

            try {
                // 6. Gọi ChatClient (Gemini) cùng tools và memory advisor
                String userMessage = request.message().trim();
                String aiMessage;
                try {
                    aiMessage = chatClient.prompt()
                            .user(userMessage)
                            .tools(bookTools)
                            .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                            .call()
                            .content();
                    aiStatus.success("CHAT");
                } catch (RuntimeException e) {
                    if (!(e instanceof BusinessException) && !(e instanceof BookTools.ToolCallLimitException)) {
                        aiStatus.failure("CHAT", "CHAT_UNAVAILABLE");
                    }
                    throw e;
                }

                // 7. Đọc lại danh sách sách thật từ DB trong transaction ngắn độc lập
                List<BookResponse> books = fetchVerifiedBooks(bookTools.getMentionedBookIds());

                // 8. Tạo messageId cho response
                String messageId = UUID.randomUUID().toString();
                return new ChatDtos.ChatResponse(messageId, aiMessage != null ? aiMessage : "", books);

            } catch (BookTools.ToolCallLimitException e) {
                rollbackMemory(conversationId, memorySnapshot);
                throw new BusinessException(503, "CHAT_TOOL_LIMIT",
                        "Yêu cầu cần quá nhiều bước tra cứu sách. Vui lòng đặt câu hỏi cụ thể hơn.");
            } catch (BusinessException e) {
                rollbackMemory(conversationId, memorySnapshot);
                throw e;
            } catch (Exception e) {
                rollbackMemory(conversationId, memorySnapshot);
                log.error("Lỗi khi xử lý hội thoại AI chat: {}", e.getMessage());
                throw new BusinessException(503, "CHAT_UNAVAILABLE",
                        "Dịch vụ tư vấn AI tạm thời gián đoạn. Vui lòng thử lại sau.");
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Xác định conversationId trong session.
     * Nếu người dùng đăng nhập hoặc đổi tài khoản, xóa memory cũ và cấp ID mới.
     */
    private String resolveConversationId(HttpSession session, Authentication auth) {
        String currentOwner = (auth != null && auth.isAuthenticated()
                && auth.getPrincipal() instanceof Number principal)
                        ? principal.toString()
                        : "anonymous";

        String savedOwner = (String) session.getAttribute(CONVERSATION_OWNER_ATTR);
        String conversationId = (String) session.getAttribute(CONVERSATION_ID_ATTR);

        if (conversationId == null || !currentOwner.equals(savedOwner)) {
            if (conversationId != null && chatMemory != null) {
                chatMemory.clear(conversationId);
            }
            conversationId = UUID.randomUUID().toString();
            session.setAttribute(CONVERSATION_ID_ATTR, conversationId);
            session.setAttribute(CONVERSATION_OWNER_ATTR, currentOwner);
        }
        return conversationId;
    }

    /**
     * Khôi phục snapshot memory khi request gặp lỗi giữa chừng.
     */
    private void rollbackMemory(String conversationId, List<Message> snapshot) {
        if (chatMemory != null) {
            try {
                chatMemory.clear(conversationId);
                if (!snapshot.isEmpty()) {
                    chatMemory.add(conversationId, snapshot);
                }
            } catch (Exception e) {
                log.warn("Không thể khôi phục memory snapshot cho conversation {}: {}", conversationId, e.getMessage());
            }
        }
    }

    /**
     * Đọc lại thông tin sách mới nhất từ Database theo ID đã được tool ghi nhận.
     * Chỉ trả sách ACTIVE và còn hàng.
     */
    private List<BookResponse> fetchVerifiedBooks(List<Integer> bookIds) {
        if (bookIds.isEmpty()) {
            return List.of();
        }

        return readTemplate.execute(status -> {
            List<Book> found = bookRepository.findAllById(bookIds);
            Map<Integer, Book> map = new HashMap<>();
            for (Book b : found) {
                if ("ACTIVE".equals(b.getStatus()) && b.getStock() > 0) {
                    map.put(b.getId(), b);
                }
            }
            // Giữ đúng thứ tự mà tool đã đề xuất, tối đa 5 cuốn
            List<BookResponse> result = new ArrayList<>();
            for (Integer id : bookIds) {
                Book b = map.get(id);
                if (b != null) {
                    result.add(catalogMapper.book(b));
                }
            }
            return result;
        });
    }

    /** Dọn dẹp session khi hết hạn hoặc logout. */
    public void cleanupSession(HttpSession session) {
        try {
            String conversationId = (String) session.getAttribute(CONVERSATION_ID_ATTR);
            if (conversationId != null) {
                if (chatMemory != null) {
                    chatMemory.clear(conversationId);
                }
                conversationLocks.remove(conversationId);
            }
            rateLimiter.clear(session.getId());
        } catch (Exception ignored) {
        }
    }

    /** Dọn định kỳ các lock không còn sử dụng để tránh đầy RAM. */
    @Scheduled(fixedRate = 600000)
    public void scheduledCleanup() {
        rateLimiter.cleanup();
        conversationLocks.entrySet().removeIf(e -> !e.getValue().isLocked());
    }

    private String extractClientIp(HttpServletRequest request) {
        String xForwardedFor = request.getHeader("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isBlank()) {
            return xForwardedFor.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
