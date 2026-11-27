package com.bookstore.search;

import com.bookstore.mapper.CatalogMapper;
import com.bookstore.repository.BookRepository;
import com.bookstore.search.KeywordCandidateRepository.KeywordCandidates;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import java.util.List;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SearchServiceFailureTest {
    @Test void keywordDatabaseFailureIsNotHiddenBySemanticFallback() {
        var keywords = mock(KeywordCandidateRepository.class);
        var semantic = mock(SemanticSearchService.class);
        var books = mock(BookRepository.class);
        var service = new SearchService(books, mock(CatalogMapper.class), semantic, keywords,
                new HybridRanker(), mock(PlatformTransactionManager.class));
        var request = new SearchDtos.SearchRequest(); request.setQ("Java");
        when(keywords.search(anyString(), any(), anyInt())).thenThrow(new DataAccessResourceFailureException("offline"));
        assertThrows(DataAccessResourceFailureException.class, () -> service.search(request));
        verifyNoInteractions(semantic, books);
    }

    @Test void finalCatalogReadFailureIsNotReturnedAsAnEmptySuccessfulSearch() {
        var keywords = mock(KeywordCandidateRepository.class);
        var semantic = mock(SemanticSearchService.class);
        var books = mock(BookRepository.class);
        var transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        var service = new SearchService(books, mock(CatalogMapper.class), semantic, keywords, new HybridRanker(), transactions);
        var request = new SearchDtos.SearchRequest(); request.setQ("Java");
        when(keywords.search(anyString(), any(), anyInt())).thenReturn(new KeywordCandidates(List.of(1), Set.of()));
        when(semantic.candidates(anyString(), any(), anyInt())).thenReturn(new SemanticSearchService.CandidateResult(List.of(), "UNAVAILABLE"));
        when(books.findAll(any(org.springframework.data.jpa.domain.Specification.class), any(org.springframework.data.domain.Sort.class)))
                .thenThrow(new DataAccessResourceFailureException("catalog offline"));
        assertThrows(DataAccessResourceFailureException.class, () -> service.search(request));
    }
}
