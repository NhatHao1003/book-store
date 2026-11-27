package com.bookstore.tracking;

public final class TrackingDtos {
    private TrackingDtos() {
    }

    // searchMode is optional legacy input; the server records new searches as hybrid.
    public record ClientEvent(String eventId, ActivityEventType eventType, Integer bookId,
                              String query, String searchMode, String source) {
    }

    public record Context(String visitorId, Long accountId) {
    }
}
