package com.bookstore.repository;

import com.bookstore.entity.Book;
import com.bookstore.search.SearchDtos.BookFilters;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.Locale;

public final class BookSpecification {
    private BookSpecification() {
    }

    public static Specification<Book> filtered(BookFilters filters, String keyword) {
        return (root, query, cb) -> {
            // Fetch quan hệ một-một/nhiều-một, không fetch collection khi phân trang.
            if (query.getResultType() == Book.class) {
                root.fetch("category", JoinType.LEFT);
                root.fetch("author", JoinType.LEFT);
                root.fetch("publisher", JoinType.LEFT);
            }
            return predicates(filters, keyword).toPredicate(root, query, cb);
        };
    }

    public static Specification<Book> predicates(BookFilters filters, String keyword) {
        return (root, query, cb) -> {
            var predicates = new ArrayList<Predicate>();
            predicates.add(cb.equal(root.get("status"), "ACTIVE"));
            if (filters.categoryId() != null) {
                predicates.add(cb.equal(root.get("category").get("id"), filters.categoryId()));
            }
            if (filters.minPrice() != null) {
                predicates.add(cb.ge(root.get("price"), filters.minPrice()));
            }
            if (filters.maxPrice() != null) {
                predicates.add(cb.le(root.get("price"), filters.maxPrice()));
            }
            if (filters.inStock()) {
                predicates.add(cb.gt(root.get("stock"), 0));
            }
            if (keyword != null && !keyword.isBlank()) {
                String term = "%" + keyword.toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                predicates.add(cb.or(cb.like(cb.lower(root.get("title")), term, '\\'),
                        cb.like(cb.lower(root.join("author", JoinType.LEFT).get("name")), term, '\\'),
                        cb.like(cb.lower(root.join("publisher", JoinType.LEFT).get("name")), term, '\\'),
                        cb.like(cb.lower(root.join("category", JoinType.LEFT).get("name")), term, '\\'),
                        cb.like(cb.lower(root.get("description")), term, '\\')));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
