package io.orderflow.runtime;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;
import java.util.Optional;
import static org.mockito.Mockito.*;
import static org.testng.Assert.assertEquals;

public class DeadLetterWorkerTest {
    private DeadLetterStore store;
    private RecoveryHandler handler;
    private PlatformTransactionManager transactions;
    private SimpleMeterRegistry metrics;
    private DeadLetterWorker worker;
    private DeadLetterStore.Entry entry;

    @BeforeMethod
    public void setup() {
        store = mock(DeadLetterStore.class);
        handler = mock(RecoveryHandler.class);
        transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        metrics = new SimpleMeterRegistry();
        worker = new DeadLetterWorker(store, handler, transactions, metrics);
        entry = new DeadLetterStore.Entry(1L, "fixture", 1);
        when(store.claim()).thenReturn(Optional.of(entry), Optional.empty());
        when(store.lock(entry)).thenReturn(true);
    }

    @Test
    public void successAndBusinessHandlingCommitTogether() {
        worker.recover();
        var ordered = inOrder(transactions, store, handler);
        ordered.verify(transactions).getTransaction(any());
        ordered.verify(store).lock(entry);
        ordered.verify(handler).replay("fixture");
        ordered.verify(store).complete(entry);
        ordered.verify(transactions).commit(any());
        verify(store, never()).failed(any(), any());
        assertEquals(metrics.get("orderflow.recovery.completed").counter().count(), 1.0);
    }

    @Test
    public void failedBusinessHandlingRollsBackBeforeSchedulingRetry() {
        var failure = new IllegalStateException("fixture");
        doThrow(failure).when(handler).replay("fixture");
        worker.recover();
        var ordered = inOrder(transactions, store, handler);
        ordered.verify(handler).replay("fixture");
        ordered.verify(transactions).rollback(any());
        ordered.verify(store).failed(entry, failure);
        verify(store, never()).complete(any());
        assertEquals(metrics.get("orderflow.recovery.failed").counter().count(), 1.0);
    }

    @Test
    public void obsoleteClaimDoesNotReplay() {
        when(store.lock(entry)).thenReturn(false);
        worker.recover();
        verifyNoInteractions(handler);
        verify(store, never()).complete(any());
        verify(store, never()).failed(any(), any());
        assertEquals(metrics.get("orderflow.recovery.completed").counter().count(), 0.0);
    }
}
