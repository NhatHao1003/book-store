package com.bookstore.tracking;

import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "activity_events", uniqueConstraints = @UniqueConstraint(name = "uk_activity_event_id", columnNames = "event_id"))
public class ActivityEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    @Column(name = "event_id", nullable = false, length = 100)
    public String eventId;
    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 40)
    public ActivityEventType eventType;
    @Column(name = "visitor_id", nullable = false, length = 36, columnDefinition = "char(36)")
    public String visitorId;
    @Column(name = "account_id")
    public Long accountId;
    @Column(name = "book_id")
    public Integer bookId;
    @Column(name = "order_id")
    public Long orderId;
    @Column(name = "search_query", length = 500)
    public String query;
    @Column(name = "search_mode", length = 10)
    public String searchMode;
    @Column(length = 20)
    public String source;
    @Column(name = "created_at", nullable = false)
    public Instant createdAt;
}
