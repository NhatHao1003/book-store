package com.bookstore.search;

import com.bookstore.entity.Book;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.*;
import org.springframework.context.annotation.Import;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = {"spring.config.import=", "spring.jpa.hibernate.ddl-auto=create-drop"})
@Import(KeywordCandidateRepository.class)
class KeywordCandidateRepositoryTest {
    @Autowired TestEntityManager em;
    @Autowired KeywordCandidateRepository keywords;
    final SearchDtos.BookFilters filters = new SearchDtos.BookFilters(null, null, null, false);
    Book book(String title, String description) {
        var b = new Book(); b.title = title; b.description = description;
        b.status = "ACTIVE"; b.price = BigDecimal.TEN; b.stock = 1; em.persist(b); return b;
    }
    @Test void ranksExactPrefixContainsAndDescriptionWithStableIdsWithoutFetchJoins() {
        var description = book("Other", "Java");
        var contains = book("Learn Java", "");
        var prefix = book("Java basics", "");
        var exact = book("Java", "");
        em.flush();
        var result = keywords.search("Java", filters, 100);
        assertEquals(List.of(exact.id, prefix.id, contains.id, description.id), result.ids());
        assertEquals(Set.of(exact.id), result.exactTitleIds());
    }
    @Test void ranksAllFiveFieldsAndKeepsBooksWithMissingRelations() {
        var author = new com.bookstore.entity.Author(); author.name="needle"; em.persist(author);
        var category = new com.bookstore.entity.Category(); category.name="needle"; category.slug="needle"; em.persist(category);
        var publisher = new com.bookstore.entity.Publisher(); publisher.name="needle"; em.persist(publisher);
        var desc = book("Description", "needle");
        var pub = book("Publisher", ""); pub.publisher=publisher;
        var cat = book("Category", ""); cat.category=category;
        var auth = book("Author", ""); auth.author=author;
        var title = book("needle", "");
        em.flush();
        assertEquals(List.of(title.id,auth.id,cat.id,pub.id,desc.id),keywords.search("needle",filters,100).ids());
        assertEquals(List.of(cat.id),keywords.search("needle",new SearchDtos.BookFilters(category.id,null,null,false),100).ids());
    }
    @Test void escapesWildcardsAndFiltersBeforeLimit() {
        book("Java hidden", "").status = "INACTIVE";
        book("Java expensive", "").price = BigDecimal.valueOf(20);
        book("Java empty", "").stock = 0;
        var literal = book("Java 100%_\\", "");
        em.flush();
        assertEquals(List.of(literal.id), keywords.search("%_\\", filters, 100).ids());
        assertEquals(List.of(literal.id), keywords.search("Java", new SearchDtos.BookFilters(null, null, BigDecimal.TEN, true), 1).ids());
    }
}
