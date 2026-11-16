package com.bookstore.chat;

import com.bookstore.exception.BusinessException;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bộ đếm rate limit trong RAM (không dùng Redis cho đồ án).
 *
 * Quy tắc:
 * - Tối đa 20 request / 10 phút cho mỗi session / IP.
 * - Lưu queue các timestamp của request trong 10 phút gần nhất.
 * - Vượt hạn mức: ném BusinessException 429 CHAT_RATE_LIMITED.
 * - Định kỳ tự dọn các entry quá hạn để tránh rò rỉ RAM.
 */
@Component
public class ChatRateLimiter {
    private static final int MAX_REQUESTS = 20;
    private static final long WINDOW_SECONDS = 600; // 10 phút

    private final Map<String, Deque<Long>> requestLog = new ConcurrentHashMap<>();

    /**
     * Kiểm tra và ghi nhận 1 request cho key (sessionId hoặc IP).
     * Ném CHAT_RATE_LIMITED nếu vượt quá 20 request / 10 phút.
     */
    public void checkLimit(String key) {
        long now = Instant.now().getEpochSecond();
        long windowStart = now - WINDOW_SECONDS;

        requestLog.compute(key, (k, deque) -> {
            if (deque == null) {
                deque = new ArrayDeque<>();
            }
            // Loại bỏ các request đã ra ngoài cửa sổ 10 phút
            while (!deque.isEmpty() && deque.peekFirst() < windowStart) {
                deque.pollFirst();
            }
            // Kiểm tra số lượng còn lại
            if (deque.size() >= MAX_REQUESTS) {
                throw new BusinessException(429, "CHAT_RATE_LIMITED",
                        "Bạn đã gửi quá nhiều tin nhắn (tối đa 20 lượt / 10 phút). Vui lòng thử lại sau.");
            }
            deque.addLast(now);
            return deque;
        });
    }

    /** Dọn các key đã lâu không có request để giải phóng RAM. */
    public void cleanup() {
        long windowStart = Instant.now().getEpochSecond() - WINDOW_SECONDS;
        requestLog.entrySet().removeIf(entry -> {
            Deque<Long> deque = entry.getValue();
            synchronized (deque) {
                while (!deque.isEmpty() && deque.peekFirst() < windowStart) {
                    deque.pollFirst();
                }
                return deque.isEmpty();
            }
        });
    }

    /** Xóa hẳn lịch sử rate limit của session (ví dụ khi session hủy). */
    public void clear(String key) {
        if (key != null) {
            requestLog.remove(key);
        }
    }
}
