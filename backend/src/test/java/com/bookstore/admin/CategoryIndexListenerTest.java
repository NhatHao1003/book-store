package com.bookstore.admin;

import com.bookstore.CommerceApiTest;
import com.bookstore.dto.AdminDtos.CategoryWriteRequest;
import com.bookstore.entity.*;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.repository.*;
import com.bookstore.search.*;
import com.bookstore.service.CategoryService;
import org.junit.jupiter.api.*;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.*;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.boot.test.context.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties={"spring.config.import=", "spring.datasource.url=jdbc:h2:mem:category_index;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop", "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=", "ADMIN_PASSWORD=", "app.search.semantic.enabled=false", "app.ai.chat.enabled=false",
        "app.payments.sepay.enabled=false", "app.payments.sepay.virtual-account="})
@ContextConfiguration(initializers=CommerceApiTest.TestDatabaseGuard.class)
@Import(CategoryIndexListenerTest.FixtureConfiguration.class)
class CategoryIndexListenerTest {
    static class Fixture {
        final ArrayDeque<Runnable> tasks=new ArrayDeque<>();
        final List<Integer> committedIds=new ArrayList<>();
        final VectorStore store=mock(VectorStore.class);
        @TransactionalEventListener public void committed(BookChanged event) { committedIds.add(event.bookId()); }
    }
    @TestConfiguration(proxyBeanMethods=false)
    static class FixtureConfiguration {
        @Bean Fixture categoryIndexFixture() { return new Fixture(); }
        @Bean @Primary SearchIndexService categoryTestIndex(BookRepository books,CatalogMapper mapper,PlatformTransactionManager manager,Fixture fixture) {
            var factory=new DefaultListableBeanFactory();factory.registerSingleton("fakeVectorStore",fixture.store);
            return new SearchIndexService(books,mapper,manager,factory.getBeanProvider(VectorStore.class),mock(JdbcTemplate.class),
                    new SearchConfiguration.Properties(true,.45,15),fixture.tasks::add);
        }
    }
    @Autowired CategoryService service;
    @Autowired CategoryRepository categories;
    @Autowired BookRepository books;
    @Autowired PlatformTransactionManager manager;
    @Autowired Fixture fixture;
    @Autowired @Qualifier("categoryTestIndex") SearchIndexService index;
    Category category;
    int activeId;
    int inactiveId;
    @BeforeEach void seed() {
        fixture.tasks.clear();fixture.committedIds.clear();reset(fixture.store);
        category=category("Source");activeId=book(category,"ACTIVE");inactiveId=book(category,"INACTIVE");book(category("Other"),"ACTIVE");
    }
    Category category(String prefix) {
        var c=new Category();c.setName(prefix+UUID.randomUUID());c.setSlug("category-"+UUID.randomUUID());return categories.saveAndFlush(c);
    }
    int book(Category c,String status) {
        var b=new Book();b.setTitle("Index fixture");b.setCategory(c);b.setPrice(BigDecimal.TEN);b.setOriginalPrice(BigDecimal.TEN);
        b.setStatus(status);b.setStock(1);return books.saveAndFlush(b).getId();
    }
    @Test void committedRenameQueuesAffectedBooksOnly() {
        new TransactionTemplate(manager).executeWithoutResult(tx->{
            service.update(category.getId(),new CategoryWriteRequest("Renamed "+UUID.randomUUID(),category.getSlug()));
            assertTrue(fixture.tasks.isEmpty());assertTrue(fixture.committedIds.isEmpty());
        });
        assertEquals(Set.of(activeId,inactiveId),new HashSet<>(fixture.committedIds));
        assertEquals(2,fixture.tasks.size());
    }
    @Test void rollbackAndSlugOnlyNeverQueueIndexWork() {
        new TransactionTemplate(manager).executeWithoutResult(tx->{
            service.update(category.getId(),new CategoryWriteRequest("Rolled back "+UUID.randomUUID(),category.getSlug()));tx.setRollbackOnly();
        });
        assertEquals(category.getName(),categories.findById(category.getId()).orElseThrow().getName());
        service.update(category.getId(),new CategoryWriteRequest(category.getName(),"changed-"+UUID.randomUUID()));
        assertTrue(fixture.tasks.isEmpty());assertTrue(fixture.committedIds.isEmpty());
    }
    @Test void failedEmbeddingKeepsCommittedNameAndReportsExistingRetryState() {
        doThrow(new IllegalStateException("fake provider unavailable")).when(fixture.store).add(anyList());
        String name="Saved "+UUID.randomUUID();
        assertDoesNotThrow(()->service.update(category.getId(),new CategoryWriteRequest(name,category.getSlug())));
        while(!fixture.tasks.isEmpty()) fixture.tasks.remove().run();
        assertEquals(name,categories.findById(category.getId()).orElseThrow().getName());
        assertEquals("ERROR",index.syncState().status());
        assertEquals("VECTOR_SYNC_FAILED",index.syncState().errorCode());
        verify(fixture.store).add(anyList());
    }
}
