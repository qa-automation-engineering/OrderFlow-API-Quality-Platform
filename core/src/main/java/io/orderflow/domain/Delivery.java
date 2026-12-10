package io.orderflow.domain;

/** Delivery transition rules; database adapters serialize competing updates with row locks. */
public enum Delivery {
    READY, CANCELLED, SHIPPED, DELIVERED;
    public Delivery ship() { if (this != READY) throw new IllegalStateException("Cannot ship " + this); return SHIPPED; }
    public Delivery cancel() { if (this != READY) throw new IllegalStateException("Cannot cancel " + this); return CANCELLED; }
    public Delivery deliver() { if (this != SHIPPED) throw new IllegalStateException("Cannot deliver " + this); return DELIVERED; }
}
