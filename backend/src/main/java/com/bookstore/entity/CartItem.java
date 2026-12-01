package com.bookstore.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name="cart_items",
        uniqueConstraints = @UniqueConstraint(name="uk_cart_book",columnNames={"cart_id","book_id"}))
@Getter
@Setter
public class CartItem {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name="cart_id")
    private Cart cart;

    @NotNull
    @Positive
    @Column(name= "book_id", nullable = false)
    private Integer bookId;

    @Min(1)
    @Column(nullable = false)
    private int quantity;
}
