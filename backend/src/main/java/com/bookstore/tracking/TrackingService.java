package com.bookstore.tracking;

import com.bookstore.exception.BusinessException;
import com.bookstore.repository.AccountRepository;
import com.bookstore.repository.BookRepository;
import org.slf4j.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.*;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.*;
import java.util.*;

@Service
public class TrackingService {
    private static final Logger log = LoggerFactory.getLogger(TrackingService.class);
    private final ActivityEventRepository events;
    private final BookRepository books;
    private final AccountRepository accounts;
    private final TransactionTemplate transaction;
    private final boolean enabled;
    private final int retentionDays;
    private final int limit;
    // Fixed windows, bounded memory. Only the direct remote address is trusted (not X-Forwarded-For).
    private final Map<String, Bucket> buckets = new HashMap<>();

    private record Bucket(long minute, int count) {
    }

    public TrackingService(ActivityEventRepository events, BookRepository books, AccountRepository accounts,
                           PlatformTransactionManager manager,
                           @Value("${app.tracking.enabled:false}") boolean enabled,
                           @Value("${app.tracking.retention-days:90}") int retentionDays,
                           @Value("${app.tracking.rate-limit-per-minute:120}") int limit) {
        this.events = events;
        this.books = books;
        this.accounts = accounts;
        this.enabled = enabled;
        this.retentionDays = Math.max(1, retentionDays);
        this.limit = Math.max(1, limit);
        transaction = new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setTimeout(3);
    }

    public boolean enabled() {
        return enabled;
    }

    public void validate(TrackingDtos.ClientEvent r) {
        if (!VisitorIdentity.isUuid(r.eventId()) || r.eventType() == null) invalid();
        if (r.source() != null && !Set.of("CATALOG", "SEARCH", "CHAT").contains(r.source())) invalid();
        switch (r.eventType()) {
            case BOOK_VIEW, RECOMMENDATION_CLICK -> {
                if (r.bookId() == null || r.bookId() <= 0 || r.query() != null || r.searchMode() != null) invalid();
                if (r.eventType() == ActivityEventType.RECOMMENDATION_CLICK && !"CHAT".equals(r.source())) invalid();
                if (!books.findById(r.bookId()).map(b -> "ACTIVE".equals(b.getStatus())).orElse(false)) invalid();
            }
            case SEARCH_SUBMITTED -> {
                if (r.bookId() != null || r.query() == null || r.query().strip().isEmpty()
                        || r.query().strip().length() > 500 || r.searchMode() != null && !Set.of("keyword", "semantic", "hybrid").contains(r.searchMode()))
                    invalid();
            }
            default -> invalid(); // Server events must never be accepted from the browser.
        }
    }

    private static void invalid() {
        throw new BusinessException(400, "INVALID_TRACKING_EVENT", "Sự kiện tracking không hợp lệ.");
    }

    public synchronized void quota(String visitor, String ip) {
        long minute = java.time.Instant.now().getEpochSecond() / 60;
        buckets.entrySet().removeIf(e -> e.getValue().minute() != minute);
        checkBucket("v:" + visitor, minute, limit);
        checkBucket("ip:" + ip, minute, limit * 5L);
    }

    private void checkBucket(String key, long minute, long max) {
        Bucket bucket = buckets.get(key);
        if (bucket != null && bucket.count() >= max || bucket == null && buckets.size() >= 20000)
            throw new BusinessException(429, "TRACKING_RATE_LIMIT", "Quá nhiều sự kiện. Vui lòng thử lại sau.");
        buckets.put(key, new Bucket(minute, bucket == null ? 1 : bucket.count() + 1));
    }

    @Scheduled(fixedDelay = 60000)
    public synchronized void pruneQuota() {
        long minute = java.time.Instant.now().getEpochSecond() / 60;
        buckets.entrySet().removeIf(e -> e.getValue().minute() != minute);
    }

    public void recordClient(TrackingDtos.ClientEvent r, TrackingDtos.Context context) {
        var event = create(r.eventType(), r.eventId().toLowerCase(Locale.ROOT), context, r.bookId(), null);
        event.setQuery(r.query() == null ? null : r.query().strip());
        event.setSearchMode(r.eventType() == ActivityEventType.SEARCH_SUBMITTED ? "hybrid" : null);
        event.setSource(r.source() != null ? r.source() : r.eventType() == ActivityEventType.SEARCH_SUBMITTED ? "SEARCH" : "CATALOG");
        safeRecord(event);
    }

    public void recordServer(ActivityEventType type, TrackingDtos.Context context, Long bookId, Long orderId) {
        if (type != ActivityEventType.CART_ADD && type != ActivityEventType.ORDER_CREATED && type != ActivityEventType.CHAT_MESSAGE)
            throw new IllegalArgumentException("Expected server event");
        String id = type == ActivityEventType.ORDER_CREATED ? "ORDER_CREATED:" + Objects.requireNonNull(orderId) : UUID.randomUUID().toString();
        var event = create(type, id, context, bookId, orderId);
        if (type == ActivityEventType.CHAT_MESSAGE) event.setSource("CHAT");
        safeRecord(event);
    }

    private ActivityEvent create(ActivityEventType type, String id, TrackingDtos.Context c, Long bookId, Long orderId) {
        var event = new ActivityEvent();
        event.setEventId(id);
        event.setEventType(type);
        event.setVisitorId(c.visitorId());
        event.setAccountId(c.accountId());
        event.setBookId(bookId);
        event.setOrderId(orderId);
        event.setCreatedAt(LocalDateTime.now());
        return event;
    }

    // Catch OUTSIDE execute: commit/flush failures have already rolled back the separate transaction.
    public void safeRecord(ActivityEvent event) {
        if (!enabled) return;
        try {
            transaction.executeWithoutResult(status -> {
                if (event.getAccountId() != null && accounts.lockById(event.getAccountId()).isEmpty()) {
                    return;
                }
                events.saveAndFlush(event);
            });
        } catch (RuntimeException e) {
            // MariaDB duplicate key=1062; H2=23505. Other integrity errors must remain observable.
            for (Throwable cause = e; cause != null; cause = cause.getCause())
                if (cause instanceof java.sql.SQLException sql && (sql.getErrorCode() == 1062 || "23505".equals(sql.getSQLState())))
                    return;
            log.warn("Tracking write skipped ({})", e.getClass().getSimpleName());
        }
    }

    @Scheduled(cron = "0 0 3 * * *", zone = "Asia/Bangkok")
    public void cleanup() {
        if (!enabled) return;
        try {
            transaction.executeWithoutResult(status -> events.deleteExpired(LocalDateTime.now().minus(Duration.ofDays(retentionDays))));
        } catch (RuntimeException e) {
            log.warn("Tracking cleanup skipped ({})", e.getClass().getSimpleName());
        }
    }
}
