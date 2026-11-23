package com.bookstore.search;

import com.bookstore.exception.BusinessException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VectorSyncProgressTest {
    @Test
    void finishesOnlyAfterAllQueuedWorkAndCountsOnlyChangedBooks() {
        var progress = new VectorSyncProgress();
        assertEquals("IDLE", progress.snapshot().status());
        progress.queued();
        progress.queued();
        progress.started();
        progress.bookProcessed(true);
        progress.finished();

        var pending = progress.snapshot();
        assertEquals(1, pending.queuedBooks());
        assertNull(pending.finishedAt());

        progress.started();
        progress.bookProcessed(false);
        progress.vectorsRemoved(2);
        progress.finished();

        var complete = progress.snapshot();
        assertEquals("SUCCEEDED", complete.status());
        assertEquals(0, complete.queuedBooks());
        assertEquals(2, complete.processedBooks());
        assertEquals(3, complete.changedBooks());
        assertNotNull(complete.finishedAt());
    }

    @Test
    void laterSuccessfulEventDoesNotHideFailureAndManualRunResetsIt() {
        var progress = new VectorSyncProgress();
        progress.queued();
        progress.started();
        progress.failed("VECTOR_SYNC_FAILED");
        progress.finished();
        progress.queued();
        progress.started();
        progress.bookProcessed(true);
        progress.finished();

        assertEquals("ERROR", progress.snapshot().status());
        assertEquals("VECTOR_SYNC_FAILED", progress.snapshot().errorCode());

        progress.beginManual();
        var retry = progress.snapshot();
        assertNull(retry.errorCode());
        assertEquals(0, retry.processedBooks());
        assertEquals(0, retry.changedBooks());
        assertNotNull(retry.startedAt());
        assertNull(retry.finishedAt());
    }

    @Test
    void rejectedSubmissionDoesNotConsumeQueueOrPermanentlyReserveManualRun() {
        var progress = new VectorSyncProgress();
        progress.beginManual();
        var duplicate = assertThrows(BusinessException.class, progress::beginManual);
        assertEquals("VECTOR_SYNC_RUNNING", duplicate.code);
        progress.queued();
        progress.rejected();
        progress.endManual();

        assertEquals(0, progress.snapshot().queuedBooks());
        assertEquals("ERROR", progress.snapshot().status());
        assertEquals("VECTOR_QUEUE_FULL", progress.snapshot().errorCode());
        assertDoesNotThrow(progress::beginManual);
    }
}
