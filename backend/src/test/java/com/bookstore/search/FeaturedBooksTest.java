package com.bookstore.search;

import com.bookstore.entity.Book;
import com.bookstore.entity.Order;
import com.bookstore.entity.OrderItem;
import com.bookstore.repository.BookRepository;
import com.bookstore.repository.BookSpecification;
import com.bookstore.repository.FeaturedBookSpecification;
import com.bookstore.tracking.ActivityEvent;
import com.bookstore.tracking.ActivityEventType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static com.bookstore.tracking.ActivityEventType.*;
import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = {"spring.config.import=", "spring.jpa.hibernate.ddl-auto=create-drop"})
class FeaturedBooksTest {
    @Autowired TestEntityManager em;
    @Autowired BookRepository books;
    final Instant now = Instant.parse("2026-11-24T12:00:00Z");

    Book book(String title, int stock, String status) {
        var b = new Book();
        b.title = title;
        b.stock = stock;
        b.status = status;
        b.price = BigDecimal.TEN;
        em.persist(b);
        return b;
    }

    ActivityEvent event(Book book, ActivityEventType type, String visitor, Instant time) {
        var e = new ActivityEvent();
        e.eventId = UUID.randomUUID().toString();
        e.eventType = type;
        e.visitorId = visitor;
        e.bookId = book == null ? null : book.id;
        e.createdAt = time;
        em.persist(e);
        return e;
    }

    void purchase(Book book, String status) {
        var o = new Order();
        o.status = status;
        o.createdAt = now.minusSeconds(60);
        em.persist(o);
        var i = new OrderItem();
        i.order = o;
        i.bookId = book.id;
        i.quantity = 3;
        em.persist(i);
        event(null, ORDER_CREATED, "buyer", now.minusSeconds(60)).orderId = o.id;
    }

    org.springframework.data.domain.Page<Book> ranked(int page, int size) {
        em.flush();
        return books.findAll(BookSpecification.filtered(
                new SearchDtos.BookFilters(null, null, null, false), "")
                .and(FeaturedBookSpecification.ranked(now.minus(Duration.ofDays(30)), now)),
                PageRequest.of(page, size));
    }

    @Test void repeatedViewsCannotOutrankAStrongerActionFromOneVisitor() {
        var cart = book("Added to cart", 2, "ACTIVE");
        var views = book("Repeated views", 2, "ACTIVE");
        event(cart, CART_ADD, "visitor", now.minusSeconds(1));
        for (int i = 0; i < 15; i++) event(views, BOOK_VIEW, "visitor", now.minusSeconds(1));
        assertEquals(List.of(cart.id, views.id), ranked(0, 10).map(b -> b.id).getContent());
    }

    @Test void ordersAreAttributedToTheirBooksAndCancelledOrdersDoNotCount() {
        var purchased = book("Purchased", 2, "ACTIVE");
        var clicked = book("Clicked", 2, "ACTIVE");
        purchase(purchased, "CONFIRMED");
        for (int i = 0; i < 2; i++) event(clicked, RECOMMENDATION_CLICK, "visitor" + i, now.minusSeconds(1));
        purchase(clicked, "CANCELLED");
        assertEquals(List.of(purchased.id, clicked.id), ranked(0, 10).map(b -> b.id).getContent());
    }

    @Test void oldEventsAndUnattributedActionsDoNotBoostBooksAndUnavailableBooksAreExcluded() {
        var current = book("Current", 2, "ACTIVE");
        var old = book("Old", 2, "ACTIVE");
        var soldOut = book("Sold out", 0, "ACTIVE");
        var hidden = book("Hidden", 2, "INACTIVE");
        event(current, BOOK_VIEW, "v", now.minusSeconds(1));
        event(old, CART_ADD, "v", now.minus(Duration.ofDays(31)));
        event(old, SEARCH_SUBMITTED, "v", now.minusSeconds(1));
        event(old, CHAT_MESSAGE, "v", now.minusSeconds(1));
        event(soldOut, CART_ADD, "v", now.minusSeconds(1));
        event(hidden, CART_ADD, "v", now.minusSeconds(1));
        var result = ranked(0, 1);
        assertEquals(2, result.getTotalElements());
        assertEquals(2, result.getTotalPages());
        assertEquals(current.id, result.getContent().getFirst().id);
        assertEquals(old.id, ranked(1, 1).getContent().getFirst().id);
    }

    @Test void noActivityFallsBackToNewestAndPriceFilterStillApplies() {
        var first = book("First", 2, "ACTIVE");
        var second = book("Second", 2, "ACTIVE");
        second.price = BigDecimal.valueOf(100);
        assertEquals(List.of(second.id, first.id), ranked(0, 10).map(b -> b.id).getContent());
        var spec = BookSpecification.filtered(new SearchDtos.BookFilters(null, null, BigDecimal.TEN, false), "")
                .and(FeaturedBookSpecification.ranked(now.minus(Duration.ofDays(30)), now));
        assertEquals(List.of(first.id), books.findAll(spec, PageRequest.of(0, 10)).map(b -> b.id).getContent());
    }
}
