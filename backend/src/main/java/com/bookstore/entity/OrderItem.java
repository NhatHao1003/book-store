package com.bookstore.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

@Entity
@Table(name = "order_items")
public class OrderItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id")
    public Order order;

    @Column(name = "book_id")
    public Integer bookId;

    @Column(name = "book_title", length = 500)
    public String bookTitle;

    @Column(name = "unit_price", precision = 15, scale = 2)
    public BigDecimal unitPrice;

    public int quantity;

    @Column(name = "line_total", precision = 15, scale = 2)
    public BigDecimal lineTotal;
}
