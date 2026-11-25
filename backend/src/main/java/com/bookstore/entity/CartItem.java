package com.bookstore.entity;

import jakarta.persistence.*;

@Entity
@Table(name="cart_items",
        uniqueConstraints = @UniqueConstraint(name="uk_cart_book",columnNames={"cart_id","book_id"}))
public class CartItem {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    public Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name="cart_id")
    public Cart cart;

    @Column(name= "book_id", nullable = false)
    public Integer bookId;

    @Column(nullable = false)
    public int quantity;
}
