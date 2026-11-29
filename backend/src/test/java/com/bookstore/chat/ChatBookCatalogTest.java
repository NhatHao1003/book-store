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
        author.name = "Nguyễn Nhật Ánh";
        em.persist(author);
        var publisher = new Publisher();
        publisher.name = "NXB Trẻ";
        em.persist(publisher);
        var category = new Category();
        category.name = "Văn học";
        category.slug = "van-hoc";
        em.persist(category);

        var book = new Book();
        book.title = "Sách có tác giả";
        book.author = author;
        book.publisher = publisher;
        book.category = category;
        book.status = "ACTIVE";
        book.stock = 5;
        em.persist(book);
        var noAuthor = new Book();
        noAuthor.title = "Sách chưa có tác giả";
        noAuthor.category = category;
        noAuthor.status = "ACTIVE";
        noAuthor.stock = 2;
        em.persist(noAuthor);
        Integer bookId = book.id;
        Integer noAuthorId = noAuthor.id;
        Integer categoryId = category.id;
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
