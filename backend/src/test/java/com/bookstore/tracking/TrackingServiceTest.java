package com.bookstore.tracking;

import com.bookstore.entity.Account;
import com.bookstore.repository.AccountRepository;
import com.bookstore.repository.BookRepository;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.*;
import org.springframework.transaction.support.SimpleTransactionStatus;
import java.util.Optional;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class TrackingServiceTest {
    @Test void disabledNeverWritesOrDeletes() {
        var repo = mock(ActivityEventRepository.class);
        var manager = mock(PlatformTransactionManager.class);
        var service = new TrackingService(repo, mock(BookRepository.class), mock(AccountRepository.class), manager, false, 90, 120);
        service.safeRecord(new ActivityEvent()); service.cleanup();
        verifyNoInteractions(repo, manager);
    }
    @Test void databaseFailureRollsBackSeparateTransactionWithoutEscaping() {
        var repo = mock(ActivityEventRepository.class);
        var accounts = mock(AccountRepository.class);
        var manager = mock(PlatformTransactionManager.class);
        var status = new SimpleTransactionStatus();
        when(manager.getTransaction(any())).thenReturn(status);
        when(repo.saveAndFlush(any())).thenThrow(new org.springframework.dao.DataAccessResourceFailureException("offline"));
        var service = new TrackingService(repo, mock(BookRepository.class), accounts, manager, true, 90, 120);
        assertDoesNotThrow(() -> service.safeRecord(new ActivityEvent()));
        verify(manager).getTransaction(argThat(d -> d.getPropagationBehavior() == TransactionDefinition.PROPAGATION_REQUIRES_NEW));
        verify(manager).rollback(status);
    }
    @Test void skipsLateEventWhenAccountWasDeletedAndLocksExistingAccount() {
        var repo = mock(ActivityEventRepository.class);
        var accounts = mock(AccountRepository.class);
        var manager = mock(PlatformTransactionManager.class);
        when(manager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(accounts.lockById(99L)).thenReturn(Optional.empty());
        when(accounts.lockById(10L)).thenReturn(Optional.of(new Account()));
        var service = new TrackingService(repo, mock(BookRepository.class), accounts, manager, true, 90, 120);

        var missing = new ActivityEvent();
        missing.setAccountId(99L);
        service.safeRecord(missing);
        verify(repo, never()).saveAndFlush(missing);

        var present = new ActivityEvent();
        present.setAccountId(10L);
        service.safeRecord(present);
        verify(repo).saveAndFlush(present);
    }
}
