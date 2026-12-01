package com.bookstore.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

@Entity
@Table(name = "order_items")
@Getter
@Setter
public class OrderItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id")
    private Order order;

    @Column(name = "book_id")
    private Integer bookId;

    @Column(name = "book_title", length = 500)
    private String bookTitle;

    @Column(name = "unit_price", precision = 15, scale = 2)
    private BigDecimal unitPrice;

    private int quantity;

    @Column(name = "line_total", precision = 15, scale = 2)
    private BigDecimal lineTotal;
}
