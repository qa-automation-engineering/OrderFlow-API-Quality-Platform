package io.orderflow.domain;

import java.util.List;
import java.util.Objects;

/** Pure saga reducer. Durable adapters must atomically persist state and commands. */
public final class OrderSaga {
    private OrderSaga() {}

    public enum Status {
        CREATED, RESERVATION_PENDING, RESERVED, PAYMENT_PENDING, PAYMENT_UNCERTAIN,
        PAID, FULFILLING, SHIPPED, DELIVERED, CANCELLATION_PENDING, CANCELLED, FAILED
    }
    public enum Reservation { NONE, PENDING, HELD, RELEASE_PENDING, RELEASED, REJECTED, COMMITTED }
    public enum Payment { NONE, PENDING, UNCERTAIN, CAPTURED, REFUND_PENDING, REFUNDED, DECLINED }
    public enum Delivery { NONE, PENDING, READY, CANCEL_PENDING, CANCELLED, SHIPPED, DELIVERED }
    public enum Event {
        START, RESERVED, BEGIN_PAYMENT, RESERVATION_REJECTED, PAYMENT_CAPTURED, PAYMENT_DECLINED,
        PAYMENT_UNCERTAIN, DELIVERY_READY, DELIVERY_SHIPPED, DELIVERY_DELIVERED,
        DELIVERY_CANCELLED, DELIVERY_CANCEL_REJECTED, PAYMENT_REFUNDED, RESERVATION_RELEASED,
        CANCEL_REQUESTED, RESERVATION_COMMITTED
    }
    public enum Command {
        RESERVE, BEGIN_PAYMENT, CAPTURE, RECONCILE, CREATE_DELIVERY, CANCEL_DELIVERY, REFUND,
        RELEASE_RESERVATION, COMMIT_RESERVATION
    }
    public record State(Status status, Reservation reservation, Payment payment, Delivery delivery,
                        boolean cancellationRequested, boolean businessFailure) {
        public State {
            Objects.requireNonNull(status); Objects.requireNonNull(reservation);
            Objects.requireNonNull(payment); Objects.requireNonNull(delivery);
        }
        public static State created() {
            return new State(Status.CREATED, Reservation.NONE, Payment.NONE, Delivery.NONE, false, false);
        }
        public boolean terminal() { return status == Status.CANCELLED || status == Status.FAILED || status == Status.DELIVERED; }
    }
    public record Transition(State state, List<Command> commands) {
        public Transition { Objects.requireNonNull(state); commands = List.copyOf(commands); }
    }
    public static final class InvalidTransition extends IllegalStateException {
        public InvalidTransition(State s, Event e) { super("Event " + e + " is not applicable to " + s); }
    }
    private static void require(boolean condition, State s, Event e) {
        if (!condition) throw new InvalidTransition(s, e);
    }
    private static Transition result(State s, Command... commands) { return new Transition(s, List.of(commands)); }
    private static State state(Status status, Reservation r, Payment p, Delivery d, State old) {
        return new State(status, r, p, d, old.cancellationRequested(), old.businessFailure());
    }
    /** Duplicate deliveries are eliminated by the inbox. Stale state-changing events are rejected. */
    public static Transition apply(State s, Event e) {
        Objects.requireNonNull(s); Objects.requireNonNull(e);
        if (s.terminal()) {
            if (e == Event.DELIVERY_CANCEL_REJECTED && s.status == Status.DELIVERED) return result(s);
            if (e == Event.RESERVATION_COMMITTED && s.status == Status.DELIVERED && s.reservation == Reservation.HELD)
                return result(state(s.status, Reservation.COMMITTED, s.payment, s.delivery, s));
            throw new InvalidTransition(s, e);
        }
        return switch (e) {
            case START -> {
                require(s.status == Status.CREATED, s, e);
                yield result(state(Status.RESERVATION_PENDING, Reservation.PENDING, Payment.NONE, Delivery.NONE, s), Command.RESERVE);
            }
            case RESERVED -> {
                require(s.reservation == Reservation.PENDING, s, e);
                if (s.cancellationRequested) yield compensate(state(Status.CANCELLATION_PENDING, Reservation.HELD, Payment.NONE, Delivery.NONE, s));
                yield result(state(Status.RESERVED, Reservation.HELD, Payment.NONE, Delivery.NONE, s), Command.BEGIN_PAYMENT);
            }
            case BEGIN_PAYMENT -> {
                require(s.status == Status.RESERVED && s.reservation == Reservation.HELD
                        && s.payment == Payment.NONE, s, e);
                yield result(state(Status.PAYMENT_PENDING, Reservation.HELD, Payment.PENDING, Delivery.NONE, s), Command.CAPTURE);
            }
            case RESERVATION_REJECTED -> {
                require(s.reservation == Reservation.PENDING, s, e);
                yield result(new State(s.cancellationRequested ? Status.CANCELLED : Status.FAILED,
                        Reservation.REJECTED, Payment.NONE, Delivery.NONE, s.cancellationRequested, !s.cancellationRequested));
            }
            case PAYMENT_UNCERTAIN -> {
                require(s.payment == Payment.PENDING, s, e);
                yield result(state(s.cancellationRequested ? Status.CANCELLATION_PENDING : Status.PAYMENT_UNCERTAIN,
                        s.reservation, Payment.UNCERTAIN, s.delivery, s), Command.RECONCILE);
            }
            case PAYMENT_CAPTURED -> {
                require(s.payment == Payment.PENDING || s.payment == Payment.UNCERTAIN, s, e);
                if (s.cancellationRequested) yield compensate(state(Status.CANCELLATION_PENDING, s.reservation, Payment.CAPTURED, s.delivery, s));
                yield result(state(Status.PAID, s.reservation, Payment.CAPTURED, Delivery.PENDING, s), Command.CREATE_DELIVERY);
            }
            case PAYMENT_DECLINED -> {
                require(s.payment == Payment.PENDING || s.payment == Payment.UNCERTAIN, s, e);
                yield compensate(new State(Status.CANCELLATION_PENDING, s.reservation, Payment.DECLINED, s.delivery,
                        s.cancellationRequested, !s.cancellationRequested));
            }
            case DELIVERY_READY -> {
                require(s.delivery == Delivery.PENDING, s, e);
                State ready = state(s.cancellationRequested ? Status.CANCELLATION_PENDING : Status.FULFILLING,
                        s.reservation, s.payment, Delivery.READY, s);
                yield s.cancellationRequested ? compensate(ready) : result(ready);
            }
            case DELIVERY_SHIPPED -> {
                if (s.delivery == Delivery.SHIPPED) yield result(s);
                require(s.delivery == Delivery.READY || s.delivery == Delivery.CANCEL_PENDING, s, e);
                // Shipment won the race. Cancellation cannot issue financial compensation.
                yield result(new State(Status.SHIPPED, s.reservation, s.payment, Delivery.SHIPPED, false, false), Command.COMMIT_RESERVATION);
            }
            case DELIVERY_DELIVERED -> {
                require(s.delivery == Delivery.SHIPPED, s, e);
                yield result(state(Status.DELIVERED, s.reservation, s.payment, Delivery.DELIVERED, s));
            }
            case DELIVERY_CANCELLED -> {
                require(s.delivery == Delivery.CANCEL_PENDING, s, e);
                yield compensate(state(Status.CANCELLATION_PENDING, s.reservation, s.payment, Delivery.CANCELLED, s));
            }
            case DELIVERY_CANCEL_REJECTED -> {
                require(s.delivery == Delivery.CANCEL_PENDING || s.delivery == Delivery.SHIPPED || s.delivery == Delivery.DELIVERED, s, e);
                // If shipment event has already been consumed, rejection is informational.
                if (s.delivery == Delivery.SHIPPED || s.delivery == Delivery.DELIVERED) yield result(s);
                yield result(new State(Status.SHIPPED, s.reservation, s.payment, Delivery.SHIPPED, false, false), Command.COMMIT_RESERVATION);
            }
            case PAYMENT_REFUNDED -> {
                require(s.payment == Payment.REFUND_PENDING, s, e);
                yield compensate(state(Status.CANCELLATION_PENDING, s.reservation, Payment.REFUNDED, s.delivery, s));
            }
            case RESERVATION_RELEASED -> {
                require(s.reservation == Reservation.RELEASE_PENDING, s, e);
                yield compensate(state(Status.CANCELLATION_PENDING, Reservation.RELEASED, s.payment, s.delivery, s));
            }
            case RESERVATION_COMMITTED -> {
                require(s.reservation == Reservation.HELD && (s.delivery == Delivery.SHIPPED || s.delivery == Delivery.DELIVERED), s, e);
                yield result(state(s.status, Reservation.COMMITTED, s.payment, s.delivery, s));
            }
            case CANCEL_REQUESTED -> {
                require(!s.cancellationRequested && !s.businessFailure && s.delivery != Delivery.SHIPPED && s.delivery != Delivery.DELIVERED, s, e);
                yield compensate(new State(Status.CANCELLATION_PENDING, s.reservation, s.payment, s.delivery, true, false));
            }
        };
    }
    private static Transition compensate(State s) {
        if (s.delivery == Delivery.PENDING || s.delivery == Delivery.CANCEL_PENDING || s.payment == Payment.PENDING
                || s.payment == Payment.UNCERTAIN || s.payment == Payment.REFUND_PENDING || s.reservation == Reservation.PENDING
                || s.reservation == Reservation.RELEASE_PENDING) return result(s);
        if (s.delivery == Delivery.READY) return result(state(Status.CANCELLATION_PENDING, s.reservation, s.payment, Delivery.CANCEL_PENDING, s), Command.CANCEL_DELIVERY);
        if (s.payment == Payment.CAPTURED) return result(state(Status.CANCELLATION_PENDING, s.reservation, Payment.REFUND_PENDING, s.delivery, s), Command.REFUND);
        if (s.reservation == Reservation.HELD) return result(state(Status.CANCELLATION_PENDING, Reservation.RELEASE_PENDING, s.payment, s.delivery, s), Command.RELEASE_RESERVATION);
        if (s.reservation == Reservation.COMMITTED || s.delivery == Delivery.SHIPPED || s.delivery == Delivery.DELIVERED)
            throw new IllegalStateException("Cannot compensate a shipped order");
        return result(state(s.businessFailure ? Status.FAILED : Status.CANCELLED, s.reservation, s.payment, s.delivery, s));
    }
}
