package com.bookstore.tracking;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "activity_events", uniqueConstraints = @UniqueConstraint(name = "uk_activity_event_id", columnNames = "event_id"))
@Getter
@Setter
public class ActivityEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "event_id", nullable = false, length = 100)
    private String eventId;
    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 40)
    private ActivityEventType eventType;
    @Column(name = "visitor_id", nullable = false, length = 36, columnDefinition = "char(36)")
    private String visitorId;
    @Column(name = "account_id")
    private Long accountId;
    @Column(name = "book_id")
    private Long bookId;
    @Column(name = "order_id")
    private Long orderId;
    @Column(name = "search_query", length = 500)
    private String query;
    @Column(name = "search_mode", length = 10)
    private String searchMode;
    @Column(length = 20)
    private String source;
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
