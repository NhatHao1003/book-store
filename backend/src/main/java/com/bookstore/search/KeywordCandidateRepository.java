package com.bookstore.search;

import com.bookstore.entity.Book;
import com.bookstore.repository.BookSpecification;
import com.bookstore.search.SearchDtos.BookFilters;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.JoinType;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

@Repository
public class KeywordCandidateRepository {
    private final EntityManager entities;
    public KeywordCandidateRepository(EntityManager entities) { this.entities = entities; }
    public record KeywordCandidates(List<Integer> ids, Set<Integer> exactTitleIds) {}

    @Transactional(readOnly = true)
    public KeywordCandidates search(String q, BookFilters filters, int limit) {
        var cb = entities.getCriteriaBuilder();
        var query = cb.createTupleQuery();
        var book = query.from(Book.class);
        String escaped = q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        var exact = cb.equal(book.get("title"), q);
        var rank = cb.<Integer>selectCase().when(exact, 0)
                .when(cb.like(book.get("title"), escaped + "%", '\\'), 1)
                .when(cb.like(book.get("title"), "%" + escaped + "%", '\\'), 2)
                .when(cb.like(book.join("author", JoinType.LEFT).get("name"), "%" + escaped + "%", '\\'), 3)
                .when(cb.like(book.join("category", JoinType.LEFT).get("name"), "%" + escaped + "%", '\\'), 4)
                .when(cb.like(book.join("publisher", JoinType.LEFT).get("name"), "%" + escaped + "%", '\\'), 5)
                .otherwise(6);
        query.multiselect(book.get("id"), rank)
                .where(BookSpecification.predicates(filters, q).toPredicate(book, query, cb))
                .orderBy(cb.asc(rank), cb.asc(book.get("id")));
        var ids = new ArrayList<Integer>();
        var exactIds = new HashSet<Integer>();
        for (var row : entities.createQuery(query).setMaxResults(limit).getResultList()) {
            Integer id = row.get(0, Integer.class);
            ids.add(id);
            if (row.get(1, Integer.class) == 0) exactIds.add(id);
        }
        return new KeywordCandidates(List.copyOf(ids), Set.copyOf(exactIds));
    }
}
