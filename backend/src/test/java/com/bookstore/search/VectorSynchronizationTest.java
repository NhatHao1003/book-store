package com.bookstore.search;

import com.bookstore.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.ai.vectorstore.VectorStore;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class VectorSynchronizationTest extends SearchIndexServiceTest {
    SearchIndexService queued(java.util.concurrent.Executor executor) {
        var beans=new DefaultListableBeanFactory();beans.registerSingleton("store",store);
        return new SearchIndexService(books,mapper,transactions,beans.getBeanProvider(VectorStore.class),jdbc,
                new SearchConfiguration.Properties(true,.45,15),executor);
    }
    @Test void bookEventsCountProcessedBooksButOnlyCountActualChanges() {
        index.onBookChanged(new BookChanged(1));
        hashes.put(SearchIndexService.documentId(1),SearchIndexService.hash(dto));
        index.onBookChanged(new BookChanged(1));

        var state=index.syncState();
        assertEquals(2,state.processedBooks());
        assertEquals(1,state.changedBooks());
        assertEquals(0,state.queuedBooks());
        assertEquals("SUCCEEDED",state.status());
        verify(store,times(1)).add(argThat(documents -> documents.size()==1
                && documents.getFirst().getText().equals(SearchIndexService.text(dto))
                && documents.getFirst().getMetadata().get("contentHash").equals(SearchIndexService.hash(dto))));
    }
    @Test void manualSynchronizationRejectsDuplicateAndDoesNotRetryAutomatically() {
        var tasks=new ArrayDeque<Runnable>();var service=queued(tasks::add);
        service.startSynchronization();
        assertThrows(BusinessException.class,service::startSynchronization);
        doThrow(new IllegalStateException("provider secret")).when(store).add(anyList());
        tasks.remove().run();
        assertEquals("ERROR",service.syncState().status());assertTrue(tasks.isEmpty());
        verify(store,times(1)).add(anyList());
        assertFalse(service.syncState().errorCode().contains("secret"));
    }
    @Test void queueRejectionDoesNotFailBookSave() {
        var service=queued(task->{throw new RejectedExecutionException();});
        assertDoesNotThrow(()->service.onBookChanged(new BookChanged(1)));
        assertEquals("ERROR",service.syncState().status());
    }
    @Test void mutationDuringEmbeddingIsProcessedInCommitOrder() {
        var tasks=new ArrayDeque<Runnable>();var service=queued(tasks::add);
        service.onBookChanged(new BookChanged(1));
        doAnswer(call->{book.setStatus("INACTIVE");service.onBookChanged(new BookChanged(1));return null;}).when(store).add(anyList());
        tasks.remove().run();tasks.remove().run();
        var order=inOrder(store);order.verify(store).add(anyList());order.verify(store).delete(List.of(SearchIndexService.documentId(1)));
        assertEquals(0,service.syncState().queuedBooks());
    }
    @Test void healthyBooksNeverGetPerIdLookupsDuringManualSynchronization() {
        hashes.put(SearchIndexService.documentId(1),SearchIndexService.hash(dto));
        var tasks=new ArrayDeque<Runnable>();var service=queued(tasks::add);
        service.startSynchronization();tasks.remove().run();
        verify(books,never()).findById(anyInt());verify(store,never()).add(anyList());
        assertEquals("SUCCEEDED",service.syncState().status());
    }
    @Test void partialFailureKeepsSuccessfulVectorsAndRetrySkipsThem() {
        var second=new com.bookstore.entity.Book();second.setId(2);second.setStatus("ACTIVE");
        var secondDto=new com.bookstore.dto.ApiDtos.BookResponse(2,"SQL",dto.author(),dto.publisher(),dto.category(),dto.categoryId(),
                dto.price(),dto.originalPrice(),dto.stock(),dto.coverUrl(),dto.rating(),dto.description(),false,false,dto.reviewCount());
        when(books.findById(2)).thenReturn(Optional.of(second));when(mapper.book(second)).thenReturn(secondDto);
        when(books.findByStatusOrderByIdAsc(eq("ACTIVE"),any(org.springframework.data.domain.Pageable.class))).thenReturn(List.of(book,second));
        boolean[] fail={true};
        doAnswer(call->{
            java.util.List<org.springframework.ai.document.Document> docs=call.getArgument(0);
            var doc=docs.getFirst();
            if(doc.getId().equals(SearchIndexService.documentId(2)) && fail[0]) throw new IllegalStateException("provider failed");
            hashes.put(doc.getId(),doc.getMetadata().get("contentHash").toString());return null;
        }).when(store).add(anyList());
        var tasks=new ArrayDeque<Runnable>();var service=queued(tasks::add);
        service.startSynchronization();tasks.remove().run();
        assertEquals("ERROR",service.syncState().status());assertEquals(1,hashes.size());assertTrue(tasks.isEmpty());
        fail[0]=false;service.startSynchronization();tasks.remove().run();
        assertEquals("SUCCEEDED",service.syncState().status());assertEquals(2,hashes.size());
        verify(store,times(3)).add(anyList());
    }

    @Test void inspectionAndManualSynchronizationAgreeOnMissingStaleAndExtraVectors() {
        var second=new com.bookstore.entity.Book();second.setId(2);second.setStatus("ACTIVE");
        var secondDto=new com.bookstore.dto.ApiDtos.BookResponse(2,"SQL",dto.author(),dto.publisher(),dto.category(),dto.categoryId(),
                dto.price(),dto.originalPrice(),dto.stock(),dto.coverUrl(),dto.rating(),dto.description(),false,false,dto.reviewCount());
        when(books.findById(2)).thenReturn(Optional.of(second));when(mapper.book(second)).thenReturn(secondDto);
        when(books.findByStatusOrderByIdAsc(eq("ACTIVE"),any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(List.of(book,second));
        hashes.put(SearchIndexService.documentId(1),SearchIndexService.hash(dto));
        metadataBookId="999";
        hashes.put("orphan-vector","old");

        var inspection=index.inspect();
        assertEquals(2,inspection.activeBooks());
        assertEquals(2,inspection.totalVectors());
        assertEquals(1,inspection.activeVectors());
        assertEquals(0,inspection.matchedBooks());
        assertEquals(1,inspection.missingBooks());
        assertEquals(1,inspection.staleBooks());
        assertEquals(1,inspection.extraVectors());
        verifyNoInteractions(store);

        index.startSynchronization();

        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<List<org.springframework.ai.document.Document>> batches=
                org.mockito.ArgumentCaptor.forClass(List.class);
        verify(store,times(2)).add(batches.capture());
        assertEquals(List.of(1,2),batches.getAllValues().stream()
                .map(batch -> batch.getFirst().getMetadata().get("bookId")).toList());
        verify(store).delete(List.of("orphan-vector"));
        assertEquals("SUCCEEDED",index.syncState().status());
        assertEquals(2,index.syncState().processedBooks());
        assertEquals(3,index.syncState().changedBooks());
    }

    @Test void providerFailureStillRemovesExtraVectorsAndKeepsExistingBookVector() {
        hashes.put(SearchIndexService.documentId(1),"old-content");
        hashes.put("orphan-vector","old");
        doThrow(new IllegalStateException("provider failed")).when(store).add(anyList());

        index.startSynchronization();

        verify(store).delete(List.of("orphan-vector"));
        assertEquals("old-content",hashes.get(SearchIndexService.documentId(1)));
        assertEquals("ERROR",index.syncState().status());
        assertEquals(0,index.syncState().processedBooks());
        assertEquals(1,index.syncState().changedBooks());
    }

    @Test void rejectedManualSubmissionCanBeRetriedAndPollingNeverReadsCatalog() {
        var tasks=new ArrayDeque<Runnable>();
        boolean[] reject={true};
        var service=queued(task->{
            if(reject[0]) throw new RejectedExecutionException();
            tasks.add(task);
        });
        var failure=assertThrows(BusinessException.class,service::startSynchronization);
        assertEquals("VECTOR_QUEUE_FULL",failure.code);
        assertEquals(0,service.syncState().queuedBooks());

        reject[0]=false;
        assertEquals("QUEUED",service.startSynchronization().status());
        assertEquals(1,service.syncState().queuedBooks());
        verifyNoInteractions(books,jdbc,store);
        tasks.remove().run();
        assertEquals("SUCCEEDED",service.syncState().status());
    }
}
