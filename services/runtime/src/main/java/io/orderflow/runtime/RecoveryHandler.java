package io.orderflow.runtime;

/** Replay the exact stored envelope through the owning service's normal handler. */
@FunctionalInterface
public interface RecoveryHandler {
    void replay(String payload);
}
