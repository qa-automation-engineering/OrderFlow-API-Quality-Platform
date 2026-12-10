package io.orderflow.runtime;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Counter;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Bounded automatic retry; success is atomic with the owning service transaction. */
@Component
public class DeadLetterWorker {
    private final DeadLetterStore store;
    private final RecoveryHandler handler;
    private final TransactionTemplate transaction;
    private final Counter completedCounter;
    private final Counter failureCounter;

    public DeadLetterWorker(DeadLetterStore store, RecoveryHandler handler,
                            PlatformTransactionManager manager, MeterRegistry metrics) {
        this.store = store;
        this.handler = handler;
        this.transaction = new TransactionTemplate(manager);
        this.completedCounter = metrics.counter("orderflow.recovery.completed");
        this.failureCounter = metrics.counter("orderflow.recovery.failed");
    }

    @Scheduled(fixedDelayString = "${orderflow.recovery.delay-ms:1000}")
    public void recover() {
        for (int i = 0; i < 8; i++) {
            var next = store.claim();
            if (next.isEmpty()) {
                return;
            }
            var entry = next.get();
            try {
                Boolean completed = transaction.execute(status -> {
                    if (!store.lock(entry)) {
                        return false;
                    }
                    handler.replay(entry.payload());
                    store.complete(entry);
                    return true;
                });
                if (Boolean.TRUE.equals(completed)) {
                    completedCounter.increment();
                }
            } catch (RuntimeException failure) {
                store.failed(entry, failure);
                failureCounter.increment();
            }
        }
    }
}
