package com.bookstore.search;

import com.bookstore.dto.ApiDtos.BookResponse;
import com.bookstore.entity.Book;
import com.bookstore.exception.BusinessException;
import com.bookstore.mapper.CatalogMapper;
import com.bookstore.repository.BookRepository;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.transaction.PlatformTransactionManager;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ChatSemanticRegressionTest {
    @Test
    @SuppressWarnings("unchecked")
    void chatRetainsFiveAndTwentyLimitsWithSingleEmbeddingSearch() {
        var store = mock(VectorStore.class);
        ObjectProvider<VectorStore> stores = mock(ObjectProvider.class);
        when(stores.getIfAvailable()).thenReturn(store);
        var index = mock(SearchIndexService.class);
        when(index.countVectors()).thenReturn(25);
        var documents = IntStream.rangeClosed(1, 25).mapToObj(id -> Document.builder().text("book")
                .metadata(Map.of("bookId", id)).score(.9).build()).toList();
        when(store.similaritySearch(any(org.springframework.ai.vectorstore.SearchRequest.class))).thenReturn(documents);
        var books = mock(BookRepository.class);
        var mapper = mock(CatalogMapper.class);
        var catalog = IntStream.rangeClosed(1, 25).mapToObj(id -> {
            var book = new Book(); book.setId(id);
            var response = mock(BookResponse.class); when(response.id()).thenReturn(id);
            when(mapper.book(book)).thenReturn(response);
            return book;
        }).toList();
        when(books.findAll(any(Specification.class))).thenReturn(catalog);
        var service = new SemanticSearchService(stores, index, books, mapper,
                new SearchConfiguration.Properties(true, .45, 15), mock(PlatformTransactionManager.class),
                mock(ObjectProvider.class), mock(VectorCandidateRepository.class));
        var filters = new SearchDtos.BookFilters(null, null, null, false);
        assertEquals(5, service.search(new SearchDtos.SemanticQuery("query", filters, 5)).items().size());
        assertEquals(20, service.search(new SearchDtos.SemanticQuery("query", filters, 20)).items().size());
        verify(store, times(2)).similaritySearch(any(org.springframework.ai.vectorstore.SearchRequest.class));
        when(store.similaritySearch(any(org.springframework.ai.vectorstore.SearchRequest.class)))
                .thenThrow(new IllegalStateException("provider"));
        var error = assertThrows(BusinessException.class,
                () -> service.search(new SearchDtos.SemanticQuery("query", filters, 5)));
        assertEquals("SEMANTIC_UNAVAILABLE", error.code);
        assertEquals(503, error.status);
    }
}
