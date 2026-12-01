package com.bookstore.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "categories", uniqueConstraints = {
        @UniqueConstraint(name="uk_categories_name",columnNames="name"),
        @UniqueConstraint(name="uk_categories_slug",columnNames="slug")})
@Getter
@Setter
public class Category {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @NotBlank
    @Size(max = 150)
    @Column(nullable=false,length=150)
    private String name;

    @NotBlank
    @Size(max = 150)
    @Column(nullable=false,length=150)
    private String slug;
}
