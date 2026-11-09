package com.bookstore.service;

import com.bookstore.entity.Book;
import com.bookstore.repository.*;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.dto.ApiDtos.*;
import com.bookstore.exception.BusinessException;
import com.bookstore.search.SemanticBookSearch;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import jakarta.persistence.criteria.JoinType;

import java.math.BigDecimal;
import java.util.*;

@Service
public class BookService {
    private final BookRepository books;

    private final CategoryRepository categories;

    private final CatalogMapper mapper;

    private final SemanticBookSearch semantic;

    public BookService(BookRepository b, CategoryRepository c, CatalogMapper m, SemanticBookSearch semantic) {
        books = b;
        categories = c;
        mapper = m;
        this.semantic = semantic;
    }

    @Transactional(readOnly = true)
    public List<CategoryResponse> categories() {
        return categories.findAll(Sort.by("id")).stream().map(mapper::category).toList();
    }

    @Transactional(readOnly = true)
    public BookResponse detail(Integer id) {
        return mapper.book(active(id));
    }

    public Book active(Integer id) {
        return books.findById(id).filter(b -> "ACTIVE".equals(b.status))
                .orElseThrow(() -> new BusinessException(404, "BOOK_UNAVAILABLE", "Sách không khả dụng."));
    }

    public BookSearchResponse search(String q, Integer categoryId, BigDecimal minPrice, BigDecimal maxPrice,
                                             boolean inStock, String sort, int page, int size) {
        if (page < 0 || size < 1 || size > 48 || (minPrice != null && minPrice.signum() < 0) ||
                (maxPrice != null && (maxPrice.signum() < 0 || minPrice != null && maxPrice.compareTo(minPrice) < 0)))
            throw new BusinessException(400, "INVALID_FILTER", "Bộ lọc hoặc phân trang không hợp lệ.");
        if (q != null && q.length() > 500)
            throw new BusinessException(400, "INVALID_QUERY", "Nội dung tìm kiếm tối đa 500 ký tự.");
        Sort ordering = switch (sort) {
            case "price_asc" -> Sort.by("price").ascending();
            case "price_desc" -> Sort.by("price").descending();
            case "title_asc" -> Sort.by("title").ascending();
            case "relevance", "featured", "newest" -> Sort.by("id").descending();
            default -> throw new BusinessException(400, "INVALID_SORT", "Thứ tự sắp xếp không hợp lệ.");
        };
        var metadata = new SearchMetadata("keyword", "EMPTY_QUERY", "");
        if (q != null && !q.isBlank()) {
            var ranked = semantic.fallback("DISABLED");
            if (semantic.configured()) {
                var eligible = books.findAll(specification(null, categoryId, minPrice, maxPrice, inStock),
                        PageRequest.of(0, semantic.maxBooks() + 1, Sort.by("id")))
                        .getContent().stream().map(mapper::book).toList();
                // Repository reads finish before any remote embedding call.
                ranked = semantic.search(q, eligible);
            } else {
                ranked = semantic.search(q, List.of());
            }
            metadata = ranked.metadata();
            if (ranked.hybrid()) {
                var ids = ranked.books().stream().map(BookResponse::id).toList();
                var fresh = new HashMap<Integer, BookResponse>();
                if (!ids.isEmpty()) {
                    var current = specification(null, categoryId, minPrice, maxPrice, inStock)
                            .and((root, query, cb) -> root.get("id").in(ids));
                    books.findAll(current, Sort.by("id")).stream().map(mapper::book)
                            .forEach(book -> fresh.put(book.id(), book));
                }
                var matches = new ArrayList<>(ranked.books().stream()
                        .map(book -> fresh.get(book.id())).filter(Objects::nonNull).toList());
                Comparator<BookResponse> comparator = switch (sort) {
                    case "price_asc" -> Comparator.comparing(BookResponse::price).thenComparing(BookResponse::id);
                    case "price_desc" -> Comparator.comparing(BookResponse::price).reversed().thenComparing(BookResponse::id);
                    case "title_asc" -> Comparator.comparing(BookResponse::title).thenComparing(BookResponse::id);
                    case "featured", "newest" -> Comparator.comparing(BookResponse::id).reversed();
                    default -> null;
                };
                if (comparator != null)
                    matches.sort(comparator);
                int start = (int) Math.min((long) page * size, matches.size());
                int end = Math.min(start + size, matches.size());
                return new BookSearchResponse(List.copyOf(matches.subList(start, end)), page, size,
                        matches.size(), (matches.size() + size - 1) / size, metadata);
            }
        }

        var result = books.findAll(specification(q, categoryId, minPrice, maxPrice, inStock),
                PageRequest.of(page, size, ordering.and(Sort.by("id"))));
        return new BookSearchResponse(result.map(mapper::book).getContent(), page, size, result.getTotalElements(),
                result.getTotalPages(), metadata);
    }

    private Specification<Book> specification(String q, Integer categoryId, BigDecimal minPrice,
                                               BigDecimal maxPrice, boolean inStock) {
        return (root, query, cb) -> {
            boolean count = Long.class.equals(query.getResultType());
            if (!count) {
                root.fetch("category", JoinType.LEFT);
                root.fetch("author", JoinType.LEFT);
                root.fetch("publisher", JoinType.LEFT);
            }
            var predicates = new ArrayList<jakarta.persistence.criteria.Predicate>();
            predicates.add(cb.equal(root.get("status"), "ACTIVE"));
            if (categoryId != null)
                predicates.add(cb.equal(root.get("category").get("id"), categoryId));
            if (minPrice != null)
                predicates.add(cb.ge(root.get("price"), minPrice));
            if (maxPrice != null)
                predicates.add(cb.le(root.get("price"), maxPrice));
            if (inStock)
                predicates.add(cb.gt(root.get("stock"), 0));
            if (q != null && !q.isBlank()) {
                String term = "%" + q.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                        .replace("_", "\\_") + "%";
                predicates.add(cb.or(cb.like(cb.lower(root.get("title")), term, '\\'),
                        cb.like(cb.lower(root.join("author", JoinType.LEFT).get("name")), term, '\\'),
                        cb.like(cb.lower(root.join("publisher", JoinType.LEFT).get("name")), term, '\\')));
            }
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
    }
}
