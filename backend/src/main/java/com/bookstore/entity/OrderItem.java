package com.bookstore.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Entity
@Table(name = "order_items")
@Getter
@Setter
public class OrderItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id")
    private Order order;

    @NotNull
    @Positive
    @Column(name = "book_id")
    private Long bookId;

    @NotBlank
    @Size(max = 500)
    @Column(name = "book_title", length = 500)
    private String bookTitle;

    @NotNull
    @DecimalMin("0.00")
    @Column(name = "unit_price", precision = 15, scale = 2)
    private BigDecimal unitPrice;

    @Min(1)
    private int quantity;

    @NotNull
    @DecimalMin("0.00")
    @Column(name = "line_total", precision = 15, scale = 2)
    private BigDecimal lineTotal;
}
