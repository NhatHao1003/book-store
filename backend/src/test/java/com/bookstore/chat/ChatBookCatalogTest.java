package com.bookstore.chat;

import com.bookstore.entity.Author;
import com.bookstore.entity.Book;
import com.bookstore.entity.Category;
import com.bookstore.entity.Publisher;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.mapper.CatalogMapperImpl;
import com.bookstore.repository.BookRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.context.annotation.Import;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(properties = {"spring.config.import=", "spring.jpa.hibernate.ddl-auto=create-drop"})
@Import(CatalogMapperImpl.class)
class ChatBookCatalogTest {
    @Autowired TestEntityManager em;
    @Autowired BookRepository books;
    @Autowired CatalogMapper mapper;

    @Test
    void batchLookupForChatCardsKeepsCatalogNamesAndBooksWithoutOptionalRelations() {
        var author = new Author();
        author.setName("Nguyễn Nhật Ánh");
        em.persist(author);
        var publisher = new Publisher();
        publisher.setName("NXB Trẻ");
        em.persist(publisher);
        var category = new Category();
        category.setName("Văn học");
        category.setSlug("van-hoc");
        em.persist(category);

        var book = new Book();
        book.setTitle("Sách có tác giả");
        book.setAuthor(author);
        book.setPublisher(publisher);
        book.setCategory(category);
        book.setStatus("ACTIVE");
        book.setStock(5);
        em.persist(book);
        var noAuthor = new Book();
        noAuthor.setTitle("Sách chưa có tác giả");
        noAuthor.setCategory(category);
        noAuthor.setStatus("ACTIVE");
        noAuthor.setStock(2);
        em.persist(noAuthor);
        Integer bookId = book.getId();
        Integer noAuthorId = noAuthor.getId();
        Integer categoryId = category.getId();
        em.flush();
        // Match ChatService's fresh verification read, not already-loaded seed entities.
        em.clear();

        var cards = books.findAllById(List.of(bookId, noAuthorId)).stream().map(mapper::book).toList();

        assertEquals(2, cards.size());
        var card = cards.stream().filter(b -> b.id().equals(bookId)).findFirst().orElseThrow();
        assertAll(
                () -> assertEquals("Nguyễn Nhật Ánh", card.author()),
                () -> assertEquals("NXB Trẻ", card.publisher()),
                () -> assertEquals("Văn học", card.category()),
                () -> assertEquals(categoryId, card.categoryId()));
        var missing = cards.stream().filter(b -> b.id().equals(noAuthorId)).findFirst().orElseThrow();
        assertNull(missing.author());
        assertNull(missing.publisher());
        assertEquals("Văn học", missing.category());
    }
}
