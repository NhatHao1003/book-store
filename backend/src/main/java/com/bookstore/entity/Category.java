package com.bookstore.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "categories", uniqueConstraints = {
        @UniqueConstraint(name="uk_categories_name",columnNames="name"),
        @UniqueConstraint(name="uk_categories_slug",columnNames="slug")})
public class Category {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Integer id;

    @Column(nullable=false,length=150)
    public String name;

    @Column(nullable=false,length=150)
    public String slug;
}
