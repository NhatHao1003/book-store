package com.bookstore.entity;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

@Entity
@Table(name = "books")
public class Book {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Integer id;

    @Column(length = 500)
    public String title;

    @Column(length = 500)
    public String slug;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    public Category category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id")
    public Author author;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "publisher_id")
    public Publisher publisher;

    @Column(precision = 12, scale = 2)
    public BigDecimal price;

    @Column(name = "original_price", precision = 12, scale = 2)
    public BigDecimal originalPrice;

    @Column(name = "stock_quantity")
    public int stock;

    @Column(name = "sold_quantity")
    public int soldQuantity;

    @Column(name = "rating_average", precision = 3, scale = 2)
    public BigDecimal rating;

    @Column(name = "review_count", nullable = false)
    public int reviewCount;

    @Column(name = "cover_image", columnDefinition = "text")
    public String coverUrl;

    @Column(columnDefinition = "longtext")
    public String description;

    @Column(name = "is_bestseller")
    public boolean bestseller;

    @Column(name = "is_new_release")
    public boolean newRelease;

    @Column(length = 32)
    public String status;

    @Version
    public Long version;
}
