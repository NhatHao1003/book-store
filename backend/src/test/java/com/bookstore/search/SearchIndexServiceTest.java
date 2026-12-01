package com.bookstore.search;

import com.bookstore.dto.ApiDtos.BookResponse;
import com.bookstore.entity.Book;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.repository.BookRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SearchIndexServiceTest {
    BookRepository books=mock(BookRepository.class);
    CatalogMapper mapper=mock(CatalogMapper.class);
    JdbcTemplate jdbc=mock(JdbcTemplate.class);
    VectorStore store=mock(VectorStore.class);
    PlatformTransactionManager transactions=mock(PlatformTransactionManager.class);
    SearchIndexService index;
    Map<String,String> hashes=new LinkedHashMap<>();
    String metadataBookId="1";
    Book book;
    BookResponse dto=new BookResponse(1,"Java","Tác giả","NXB","Lập trình",1,BigDecimal.TEN,BigDecimal.TEN,5,"",BigDecimal.ZERO,"<p>Học Java</p>",false,false,0);

    @BeforeEach @SuppressWarnings("unchecked") void setup() {
        when(transactions.getTransaction(any())).thenAnswer(c->new SimpleTransactionStatus());
        var beans=new DefaultListableBeanFactory();beans.registerSingleton("store",store);
        index=new SearchIndexService(books,mapper,transactions,beans.getBeanProvider(VectorStore.class),jdbc,new SearchConfiguration.Properties(true,.45,15),Runnable::run);
        book=new Book();book.setId(1);book.setStatus("ACTIVE");
        when(mapper.book(book)).thenReturn(dto);
        when(books.findById(1)).thenReturn(Optional.of(book));
        when(books.findByStatusOrderByIdAsc(eq("ACTIVE"),any(Pageable.class))).thenReturn(List.of(book));
        when(jdbc.query(anyString(),any(RowMapper.class))).thenAnswer(call->{
            var rows=new ArrayList<>();RowMapper<?> rowMapper=call.getArgument(1);
            for(var entry:hashes.entrySet()) {
                var rs=mock(java.sql.ResultSet.class);when(rs.getString(1)).thenReturn(entry.getKey());when(rs.getString(2)).thenReturn(entry.getValue());when(rs.getString(3)).thenReturn(entry.getKey().equals(SearchIndexService.documentId(1))?metadataBookId:"2");
                rows.add(rowMapper.mapRow(rs,rows.size()));
            }
            return rows;
        });
        when(jdbc.query(anyString(),any(RowMapper.class),anyString())).thenAnswer(call->{
            var hash=hashes.get(call.getArgument(2,String.class));
            if(hash==null) return List.of();
            var rs=mock(java.sql.ResultSet.class);when(rs.getString(1)).thenReturn(call.getArgument(2));when(rs.getString(2)).thenReturn(hash);when(rs.getString(3)).thenReturn(call.getArgument(2).equals(SearchIndexService.documentId(1))?metadataBookId:"2");
            return List.of(((RowMapper<?>)call.getArgument(1)).mapRow(rs,0));
        });
    }
    @Test void equalCountsDoNotHideWrongIdsOrHashes() {
        hashes.put("wrong-id","old");
        var result=index.inspect();
        assertEquals(1,result.activeBooks());assertEquals(1,result.totalVectors());
        assertEquals(1,result.missingBooks());assertEquals(1,result.extraVectors());assertEquals(0,result.matchedBooks());
        hashes.clear();hashes.put(SearchIndexService.documentId(1),"old");
        assertEquals(1,index.inspect().staleBooks());
        hashes.put(SearchIndexService.documentId(1),SearchIndexService.hash(dto));
        assertEquals(1,index.inspect().matchedBooks());
        verifyNoInteractions(store);
    }
    @Test void unchangedHashSkipsEmbeddingAndInactiveDeletesWithoutEmbedding() {
        hashes.put(SearchIndexService.documentId(1),SearchIndexService.hash(dto));
        assertFalse(index.synchronizeBook(1));verify(store,never()).add(anyList());
        book.setStatus("INACTIVE");assertTrue(index.synchronizeBook(1));
        verify(store).delete(List.of(SearchIndexService.documentId(1)));
    }
    @Test void preservesTextAndIdAndDoesNotDeleteBeforeReplacement() {
        assertFalse(SearchIndexService.text(dto).contains("<p>"));
        assertTrue(SearchIndexService.text(dto).contains("Tác giả: Tác giả"));
        assertEquals(SearchIndexService.documentId(1),SearchIndexService.documentId(1));
        doThrow(new IllegalStateException("provider")).when(store).add(anyList());
        assertThrows(IllegalStateException.class,()->index.synchronizeBook(1));
        verify(store,never()).delete(anyList());
    }
    @Test void constructorDoesNotScanOrEmbed() { verifyNoInteractions(books,jdbc,store); }
    @Test void correctIdAndHashWithWrongMetadataStillNeedsSynchronization() {
        hashes.put(SearchIndexService.documentId(1),SearchIndexService.hash(dto));metadataBookId="999";
        assertEquals(1,index.inspect().staleBooks());
        assertTrue(index.synchronizeBook(1));verify(store).add(anyList());
    }
    @Test void mutationDuringProviderCallCannotReportSuccessForOldContent() {
        doAnswer(call->{book.setStatus("INACTIVE");return null;}).when(store).add(anyList());
        assertThrows(RuntimeException.class,()->index.synchronizeBook(1));
    }
}
