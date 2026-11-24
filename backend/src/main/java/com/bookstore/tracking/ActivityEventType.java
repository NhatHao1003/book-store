package com.bookstore.tracking;

public enum ActivityEventType {
    BOOK_VIEW(1),
    SEARCH_SUBMITTED(2),
    CART_ADD(5),
    ORDER_CREATED(10),
    RECOMMENDATION_CLICK(3),
    CHAT_MESSAGE(1);

    private final int weight;

    ActivityEventType(int weight) {
        this.weight = weight;
    }

    public int weight() {
        return weight;
    }
}
