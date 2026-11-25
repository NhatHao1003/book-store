package com.bookstore.tracking;

public final class TrackingDtos {
    private TrackingDtos() {
    }

    // No accountId, visitorId, timestamp or orderId can be supplied by the browser.
    public record ClientEvent(String eventId, ActivityEventType eventType, Integer bookId,
                              String query, String searchMode, String source) {
    }

    public record Context(String visitorId, Long accountId) {
    }
}
