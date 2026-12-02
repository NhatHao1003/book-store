package com.bookstore.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Entity
@Table(name = "books")
@Getter
@Setter
public class Book {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    @Size(max = 500)
    @Column(length = 500)
    private String title;

    @NotBlank
    @Size(max = 500)
    @Column(length = 500)
    private String slug;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    private Category category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id")
    private Author author;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "publisher_id")
    private Publisher publisher;

    @NotNull
    @DecimalMin("0.00")
    @Column(precision = 12, scale = 2)
    private BigDecimal price;

    @DecimalMin("0.00")
    @Column(name = "original_price", precision = 12, scale = 2)
    private BigDecimal originalPrice;

    @Min(0)
    @Column(name = "stock_quantity")
    private int stock;

    @Min(0)
    @Column(name = "sold_quantity")
    private int soldQuantity;

    @DecimalMin("0.00")
    @DecimalMax("5.00")
    @Column(name = "rating_average", precision = 3, scale = 2)
    private BigDecimal rating;

    @Min(0)
    @Column(name = "review_count", nullable = false)
    private int reviewCount;

    @Column(name = "cover_image", columnDefinition = "text")
    private String coverUrl;

    @Column(columnDefinition = "longtext")
    private String description;

    @Column(name = "is_bestseller")
    private boolean bestseller;

    @Column(name = "is_new_release")
    private boolean newRelease;

    @NotBlank
    @Size(max = 32)
    @Column(length = 32)
    private String status;

    @Version
    private Long version;
}
