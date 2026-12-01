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
        var b = new Book(); b.setTitle(title); b.setDescription(description);
        b.setStatus("ACTIVE"); b.setPrice(BigDecimal.TEN); b.setStock(1); em.persist(b); return b;
    }
    @Test void ranksExactPrefixContainsAndDescriptionWithStableIdsWithoutFetchJoins() {
        var description = book("Other", "Java");
        var contains = book("Learn Java", "");
        var prefix = book("Java basics", "");
        var exact = book("Java", "");
        em.flush();
        var result = keywords.search("Java", filters, 100);
        assertEquals(List.of(exact.getId(), prefix.getId(), contains.getId(), description.getId()), result.ids());
        assertEquals(Set.of(exact.getId()), result.exactTitleIds());
    }
    @Test void ranksAllFiveFieldsAndKeepsBooksWithMissingRelations() {
        var author = new com.bookstore.entity.Author(); author.setName("needle"); em.persist(author);
        var category = new com.bookstore.entity.Category(); category.setName("needle"); category.setSlug("needle"); em.persist(category);
        var publisher = new com.bookstore.entity.Publisher(); publisher.setName("needle"); em.persist(publisher);
        var desc = book("Description", "needle");
        var pub = book("Publisher", ""); pub.setPublisher(publisher);
        var cat = book("Category", ""); cat.setCategory(category);
        var auth = book("Author", ""); auth.setAuthor(author);
        var title = book("needle", "");
        em.flush();
        assertEquals(List.of(title.getId(),auth.getId(),cat.getId(),pub.getId(),desc.getId()),keywords.search("needle",filters,100).ids());
        assertEquals(List.of(cat.getId()),keywords.search("needle",new SearchDtos.BookFilters(category.getId(),null,null,false),100).ids());
    }
    @Test void escapesWildcardsAndFiltersBeforeLimit() {
        book("Java hidden", "").setStatus("INACTIVE");
        book("Java expensive", "").setPrice(BigDecimal.valueOf(20));
        book("Java empty", "").setStock(0);
        var literal = book("Java 100%_\\", "");
        em.flush();
        assertEquals(List.of(literal.getId()), keywords.search("%_\\", filters, 100).ids());
        assertEquals(List.of(literal.getId()), keywords.search("Java", new SearchDtos.BookFilters(null, null, BigDecimal.TEN, true), 1).ids());
    }
}
