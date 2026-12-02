package com.bookstore.repository;

import com.bookstore.entity.Book;
import com.bookstore.entity.OrderItem;
import com.bookstore.tracking.ActivityEvent;
import com.bookstore.tracking.ActivityEventType;
import jakarta.persistence.criteria.Expression;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDateTime;

/** Book-level popularity, distinct visitors per action in a rolling 30-day window. */
public final class FeaturedBookSpecification {
    private FeaturedBookSpecification() {}

    public static Specification<Book> ranked(LocalDateTime start, LocalDateTime end) {
        return (book, query, cb) -> {
            if (query.getResultType() != Long.class) {
                Expression<Long> score = cb.literal(0L);
                for (var type : new ActivityEventType[]{ActivityEventType.BOOK_VIEW,
                        ActivityEventType.RECOMMENDATION_CLICK, ActivityEventType.CART_ADD}) {
                    var count = query.subquery(Long.class);
                    var event = count.from(ActivityEvent.class);
                    count.select(cb.countDistinct(event.get("visitorId"))).where(
                            cb.equal(event.get("bookId"), book.get("id")),
                            cb.equal(event.get("eventType"), type),
                            cb.greaterThanOrEqualTo(event.get("createdAt"), start),
                            cb.lessThan(event.get("createdAt"), end));
                    score = cb.sum(score, cb.prod(count, (long) type.weight()));
                }
                // ORDER_CREATED has no bookId; attribute it through the actual order lines.
                var purchases = query.subquery(Long.class);
                var event = purchases.from(ActivityEvent.class);
                var item = purchases.from(OrderItem.class);
                var order = item.join("order");
                purchases.select(cb.countDistinct(order.get("id"))).where(
                        cb.equal(item.get("bookId"), book.get("id")),
                        cb.gt(item.get("quantity"), 0),
                        cb.equal(event.get("orderId"), order.get("id")),
                        cb.equal(event.get("eventType"), ActivityEventType.ORDER_CREATED),
                        cb.greaterThanOrEqualTo(event.get("createdAt"), start),
                        cb.lessThan(event.get("createdAt"), end),
                        order.get("status").in("PENDING", "CONFIRMED", "SHIPPING", "DELIVERED"));
                score = cb.sum(score, cb.prod(purchases, (long) ActivityEventType.ORDER_CREATED.weight()));
                query.orderBy(cb.desc(score), cb.desc(book.get("id")));
            }
            return cb.gt(book.get("stock"), 0);
        };
    }
}
