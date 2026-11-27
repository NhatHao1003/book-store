package com.bookstore.search;

import com.bookstore.repository.BookRepository;
import com.bookstore.mapper.CatalogMapper;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.PlatformTransactionManager;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SemanticCandidatesTest {
    final SearchIndexService index = mock(SearchIndexService.class);
    final VectorCandidateRepository vectors = mock(VectorCandidateRepository.class);
    final EmbeddingModel model = mock(EmbeddingModel.class);
    final SearchDtos.BookFilters filters = new SearchDtos.BookFilters(null, null, null, false);

    @SuppressWarnings("unchecked")
    SemanticSearchService service(boolean enabled) {
        ObjectProvider<VectorStore> stores = mock(ObjectProvider.class);
        ObjectProvider<EmbeddingModel> models = mock(ObjectProvider.class);
        when(models.getIfAvailable()).thenReturn(model);
        return new SemanticSearchService(stores, index, mock(BookRepository.class), mock(CatalogMapper.class),
                new SearchConfiguration.Properties(enabled, .45, 15), mock(PlatformTransactionManager.class), models, vectors);
    }

    @Test void disabledAndNoIndexAvoidEmbedding() {
        assertEquals("DISABLED", service(false).candidates("query", filters, 101).status());
        assertEquals("NO_INDEX", service(true).candidates("query", filters, 101).status());
        verifyNoInteractions(model, vectors);
    }

    @Test void embedsOnceOutsideTransactionAndPassesBoundToLiveRepository() {
        when(index.countVectors()).thenReturn(10000);
        var embedding = new float[768]; embedding[0] = 1;
        when(model.embed("query")).thenAnswer(call -> {
            assertFalse(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive());
            return embedding;
        });
        when(vectors.find(embedding, filters, .45, 101)).thenReturn(List.of(1, 2));
        var result = service(true).candidates(" query ", filters, 101);
        assertEquals("READY", result.status());
        assertEquals(List.of(1, 2), result.ids());
        verify(model).embed("query");
    }

    @Test void providerFailuresBecomeUnavailableButValidationStays400() {
        when(index.countVectors()).thenReturn(1);
        when(model.embed("query")).thenThrow(new IllegalStateException("secret"));
        assertEquals("UNAVAILABLE", service(true).candidates("query", filters, 101).status());
        assertThrows(com.bookstore.exception.BusinessException.class,
                () -> service(true).candidates("x".repeat(501), filters, 101));
    }
}
