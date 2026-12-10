package io.orderflow.domain;

import java.util.Objects;

/** Monetary values use integer minor units. No binary floating-point or external payments. */
public final class Payment {
    private Payment() {}
    public enum Status { PENDING, UNCERTAIN, CAPTURED, DECLINED, REFUNDED }
    public record Ledger(long requested, long captured, long refunded, Status status) {
        public Ledger {
            Objects.requireNonNull(status);
            if (requested <= 0 || captured < 0 || refunded < 0 || captured > requested || refunded > captured)
                throw new IllegalArgumentException("Invalid monetary invariant");
            if ((status == Status.PENDING || status == Status.UNCERTAIN || status == Status.DECLINED) && (captured != 0 || refunded != 0))
                throw new IllegalArgumentException("Unconfirmed capture");
            if ((status == Status.CAPTURED || status == Status.REFUNDED) && captured != requested)
                throw new IllegalArgumentException("Capture does not match request");
            if (status == Status.REFUNDED && refunded != captured || status == Status.CAPTURED && refunded == captured)
                throw new IllegalArgumentException("Invalid refund state");
        }
        public static Ledger open(long amount) { return new Ledger(amount, 0, 0, Status.PENDING); }
        public long net() { return captured - refunded; }
    }
    public static Ledger uncertain(Ledger l) { require(l.status == Status.PENDING); return new Ledger(l.requested, 0, 0, Status.UNCERTAIN); }
    public static Ledger confirm(Ledger l, boolean approved) {
        require(l.status == Status.PENDING || l.status == Status.UNCERTAIN);
        return new Ledger(l.requested, approved ? l.requested : 0, 0, approved ? Status.CAPTURED : Status.DECLINED);
    }
    public static Ledger refund(Ledger l, long amount) {
        require(l.status == Status.CAPTURED);
        if (amount <= 0 || amount > l.net()) throw new IllegalArgumentException("Refund exceeds available amount");
        long next = Math.addExact(l.refunded, amount);
        return new Ledger(l.requested, l.captured, next, next == l.captured ? Status.REFUNDED : Status.CAPTURED);
    }
    private static void require(boolean ok) { if (!ok) throw new IllegalStateException("Invalid payment transition"); }
}
