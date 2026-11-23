package com.bookstore.admin;

import com.bookstore.dto.AdminDtos.BookWriteRequest;
import com.bookstore.search.*;
import com.bookstore.service.BookService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.any;

class BookIndexListenerTest extends AdminBookApiTest {
    @Autowired BookService service;
    @Autowired PlatformTransactionManager transactions;
    @MockitoSpyBean SearchIndexService index;

    @Test void rollbackDoesNotDeliverBookChangeButCommitDoes() throws Exception {
        var request=json.readValue(body(0,"ACTIVE",100000),BookWriteRequest.class);
        clearInvocations(index);
        var tx=new TransactionTemplate(transactions);
        tx.execute(status->{service.create(request);status.setRollbackOnly();return null;});
        verify(index,never()).onBookChanged(any());
        tx.execute(status->service.create(request));
        verify(index,times(1)).onBookChanged(any());
    }
    @Test void priceStockAndCoverOnlyDoNotPublishEmbeddingWork() throws Exception {
        var created=service.create(json.readValue(body(0,"ACTIVE",100000),BookWriteRequest.class));
        clearInvocations(index);
        var payload=(com.fasterxml.jackson.databind.node.ObjectNode)json.readTree(body(created.version(),"ACTIVE",120000));
        payload.put("stock",8);payload.put("coverUrl","https://example.test/new.jpg");
        service.update(created.id(),json.treeToValue(payload,BookWriteRequest.class));
        verify(index,never()).onBookChanged(any());
    }
}
