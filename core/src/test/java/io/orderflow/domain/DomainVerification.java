package io.orderflow.domain;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Supplier;
import static io.orderflow.domain.OrderSaga.*;
import static io.orderflow.domain.OrderSaga.Event.*;

/** Dependency-free verification for the same domain classes used by the Spring services. */
public final class DomainVerification {
    private record Result(String name, long millis, Throwable failure) {}
    private static final List<Result> RESULTS = new ArrayList<>();
    private static void test(String name, Runnable test) {
        long start = System.nanoTime(); Throwable failure = null;
        try { test.run(); } catch (Throwable t) { failure = t; }
        RESULTS.add(new Result(name, (System.nanoTime() - start) / 1_000_000, failure));
        System.out.println((failure == null ? "PASS " : "FAIL ") + name + (failure == null ? "" : ": " + failure));
    }
    private static void equal(Object expected, Object actual) { if (!Objects.equals(expected, actual)) throw new AssertionError("Expected " + expected + ", got " + actual); }
    private static void check(boolean condition, String reason) { if (!condition) throw new AssertionError(reason); }
    private static void reject(Class<? extends Throwable> type, Runnable fn) {
        try { fn.run(); } catch (Throwable e) { if (type.isInstance(e)) return; throw new AssertionError("Unexpected exception", e); }
        throw new AssertionError("Expected " + type.getSimpleName());
    }
    private static State after(Event... events) {
        State s = State.created(); for (Event e : events) s = apply(s, e).state(); return s;
    }
    private static void step(State previous, Event event, Status status, Command... commands) {
        Transition t = apply(previous, event); equal(status, t.state().status()); equal(List.of(commands), t.commands());
    }
    private static void saga() {
        test("SAGA-01 start reserves", () -> step(State.created(), START, Status.RESERVATION_PENDING, Command.RESERVE));
        test("SAGA-02 reservation is persisted before capture", () -> step(after(START), RESERVED, Status.RESERVED, Command.BEGIN_PAYMENT));
        test("SAGA-03 unavailable stock", () -> step(after(START), RESERVATION_REJECTED, Status.FAILED));
        test("SAGA-04 capture starts delivery", () -> step(after(START, RESERVED, BEGIN_PAYMENT), PAYMENT_CAPTURED, Status.PAID, Command.CREATE_DELIVERY));
        test("SAGA-05 decline releases stock", () -> step(after(START, RESERVED, BEGIN_PAYMENT), PAYMENT_DECLINED, Status.CANCELLATION_PENDING, Command.RELEASE_RESERVATION));
        test("SAGA-06 failure waits for compensation", () -> step(after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_DECLINED), RESERVATION_RELEASED, Status.FAILED));
        test("SAGA-07 uncertain result reconciles", () -> step(after(START, RESERVED, BEGIN_PAYMENT), PAYMENT_UNCERTAIN, Status.PAYMENT_UNCERTAIN, Command.RECONCILE));
        test("SAGA-08 uncertain approved", () -> step(after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_UNCERTAIN), PAYMENT_CAPTURED, Status.PAID, Command.CREATE_DELIVERY));
        test("SAGA-09 uncertain declined", () -> step(after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_UNCERTAIN), PAYMENT_DECLINED, Status.CANCELLATION_PENDING, Command.RELEASE_RESERVATION));
        test("SAGA-10 delivery ready", () -> step(after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_CAPTURED), DELIVERY_READY, Status.FULFILLING));
        test("SAGA-11 shipment commits stock", () -> step(after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_CAPTURED, DELIVERY_READY), DELIVERY_SHIPPED, Status.SHIPPED, Command.COMMIT_RESERVATION));
        test("SAGA-12 delivery confirmation", () -> step(after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_CAPTURED, DELIVERY_READY, DELIVERY_SHIPPED, RESERVATION_COMMITTED), DELIVERY_DELIVERED, Status.DELIVERED));
        test("SAGA-13 late commit after delivery", () -> equal(Reservation.COMMITTED, after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_CAPTURED, DELIVERY_READY, DELIVERY_SHIPPED, DELIVERY_DELIVERED, RESERVATION_COMMITTED).reservation()));
        test("SAGA-14 cancellation before start", () -> step(State.created(), CANCEL_REQUESTED, Status.CANCELLED));
        test("SAGA-15 cancellation waits for reservation", () -> step(after(START), CANCEL_REQUESTED, Status.CANCELLATION_PENDING));
        test("SAGA-16 cancellation releases confirmed reservation", () -> step(after(START, CANCEL_REQUESTED), RESERVED, Status.CANCELLATION_PENDING, Command.RELEASE_RESERVATION));
        test("SAGA-17 cancelled unavailable stock", () -> step(after(START, CANCEL_REQUESTED), RESERVATION_REJECTED, Status.CANCELLED));
        test("SAGA-18 cancellation waits for payment", () -> step(after(START, RESERVED, BEGIN_PAYMENT), CANCEL_REQUESTED, Status.CANCELLATION_PENDING));
        test("SAGA-19 cancel during uncertain capture", () -> step(after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_UNCERTAIN), CANCEL_REQUESTED, Status.CANCELLATION_PENDING));
        test("SAGA-20 capture after cancellation refunds", () -> step(after(START, RESERVED, BEGIN_PAYMENT, CANCEL_REQUESTED, PAYMENT_UNCERTAIN), PAYMENT_CAPTURED, Status.CANCELLATION_PENDING, Command.REFUND));
        test("SAGA-21 refund before release", () -> step(after(START, RESERVED, BEGIN_PAYMENT, CANCEL_REQUESTED, PAYMENT_CAPTURED), PAYMENT_REFUNDED, Status.CANCELLATION_PENDING, Command.RELEASE_RESERVATION));
        test("SAGA-22 cancel completes only after release", () -> step(after(START, RESERVED, BEGIN_PAYMENT, CANCEL_REQUESTED, PAYMENT_CAPTURED, PAYMENT_REFUNDED), RESERVATION_RELEASED, Status.CANCELLED));
        test("SAGA-23 waits for delivery creation", () -> step(after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_CAPTURED), CANCEL_REQUESTED, Status.CANCELLATION_PENDING));
        test("SAGA-24 late delivery ready cancels", () -> step(after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_CAPTURED, CANCEL_REQUESTED), DELIVERY_READY, Status.CANCELLATION_PENDING, Command.CANCEL_DELIVERY));
        test("SAGA-25 ready delivery cancellation", () -> step(after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_CAPTURED, DELIVERY_READY), CANCEL_REQUESTED, Status.CANCELLATION_PENDING, Command.CANCEL_DELIVERY));
        test("SAGA-26 delivery cancelled refunds", () -> step(after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_CAPTURED, DELIVERY_READY, CANCEL_REQUESTED), DELIVERY_CANCELLED, Status.CANCELLATION_PENDING, Command.REFUND));
        test("SAGA-27 shipment wins race", () -> step(after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_CAPTURED, DELIVERY_READY, CANCEL_REQUESTED), DELIVERY_SHIPPED, Status.SHIPPED, Command.COMMIT_RESERVATION));
        test("SAGA-28 cancellation rejection wins ordering race", () -> step(after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_CAPTURED, DELIVERY_READY, CANCEL_REQUESTED), DELIVERY_CANCEL_REJECTED, Status.SHIPPED, Command.COMMIT_RESERVATION));
        test("SAGA-29 late shipment no duplicate commit", () -> step(after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_CAPTURED, DELIVERY_READY, CANCEL_REQUESTED, DELIVERY_CANCEL_REJECTED), DELIVERY_SHIPPED, Status.SHIPPED));
        test("SAGA-30 late cancellation rejection informational", () -> step(after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_CAPTURED, DELIVERY_READY, CANCEL_REQUESTED, DELIVERY_SHIPPED, DELIVERY_DELIVERED), DELIVERY_CANCEL_REJECTED, Status.DELIVERED));
        test("SAGA-31 cannot cancel shipped", () -> reject(InvalidTransition.class, () -> after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_CAPTURED, DELIVERY_READY, DELIVERY_SHIPPED, CANCEL_REQUESTED)));
        test("SAGA-32 cannot ship without capture", () -> reject(InvalidTransition.class, () -> after(START, RESERVED, BEGIN_PAYMENT, DELIVERY_SHIPPED)));
        test("SAGA-33 cannot confirm refund without request", () -> reject(InvalidTransition.class, () -> after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_CAPTURED, PAYMENT_REFUNDED)));
        test("SAGA-34 cannot accept duplicate reservation transition", () -> reject(InvalidTransition.class, () -> after(START, RESERVED, BEGIN_PAYMENT, RESERVED)));
        test("SAGA-35 cannot deliver before shipping", () -> reject(InvalidTransition.class, () -> after(START, RESERVED, BEGIN_PAYMENT, PAYMENT_CAPTURED, DELIVERY_READY, DELIVERY_DELIVERED)));
        test("SAGA-36 cancelled cannot restart", () -> reject(InvalidTransition.class, () -> after(CANCEL_REQUESTED, START)));
        test("SAGA-37 payment decline after cancel", () -> step(after(START, RESERVED, BEGIN_PAYMENT, CANCEL_REQUESTED, PAYMENT_UNCERTAIN, PAYMENT_DECLINED), RESERVATION_RELEASED, Status.CANCELLED));
        test("SAGA-38 cancellation request cannot repeat", () -> reject(InvalidTransition.class, () -> after(START, CANCEL_REQUESTED, CANCEL_REQUESTED)));
        test("SAGA-39 exhaustive reachable-state invariants", DomainVerification::explore);
        test("SAGA-40 begin payment from reserved", () -> step(after(START, RESERVED), BEGIN_PAYMENT, Status.PAYMENT_PENDING, Command.CAPTURE));
        test("SAGA-41 cancellation while reserved releases", () -> step(after(START, RESERVED), CANCEL_REQUESTED, Status.CANCELLATION_PENDING, Command.RELEASE_RESERVATION));
        test("SAGA-42 cannot begin payment before reservation", () -> reject(InvalidTransition.class, () -> after(START, BEGIN_PAYMENT)));
        test("SAGA-43 cancellation while reserved prevents payment", () -> reject(InvalidTransition.class, () -> after(START, RESERVED, CANCEL_REQUESTED, BEGIN_PAYMENT)));
    }
    private static void explore() {
        Set<State> seen = new HashSet<>(); Deque<State> queue = new ArrayDeque<>(); queue.add(State.created());
        int legal = 0, rejected = 0;
        while (!queue.isEmpty()) {
            State s = queue.removeFirst(); if (!seen.add(s)) continue;
            if (s.status() == Status.CANCELLED || s.status() == Status.FAILED) {
                check(s.reservation() != Reservation.HELD && s.reservation() != Reservation.PENDING && s.reservation() != Reservation.RELEASE_PENDING, "terminal active reservation " + s);
                check(s.payment() != OrderSaga.Payment.CAPTURED && s.payment() != OrderSaga.Payment.PENDING && s.payment() != OrderSaga.Payment.UNCERTAIN && s.payment() != OrderSaga.Payment.REFUND_PENDING, "terminal unresolved payment " + s);
                check(s.delivery() == OrderSaga.Delivery.NONE || s.delivery() == OrderSaga.Delivery.CANCELLED, "terminal active delivery " + s);
            }
            if (s.delivery() == OrderSaga.Delivery.SHIPPED || s.delivery() == OrderSaga.Delivery.DELIVERED) {
                equal(OrderSaga.Payment.CAPTURED, s.payment()); check(!s.cancellationRequested(), "shipped and cancelled");
                check(s.reservation() == Reservation.HELD || s.reservation() == Reservation.COMMITTED, "shipped without stock");
            }
            for (Event e : Event.values()) {
                try {
                    Transition t = apply(s, e); legal++;
                    if (t.commands().contains(Command.REFUND)) check(t.state().delivery() == OrderSaga.Delivery.NONE || t.state().delivery() == OrderSaga.Delivery.CANCELLED, "refund without delivery cancellation");
                    if (t.commands().contains(Command.RELEASE_RESERVATION)) check(t.state().payment() == OrderSaga.Payment.NONE || t.state().payment() == OrderSaga.Payment.DECLINED || t.state().payment() == OrderSaga.Payment.REFUNDED, "release with unresolved money");
                    queue.add(t.state());
                } catch (InvalidTransition ignored) { rejected++; }
            }
        }
        check(seen.size() >= 20 && legal > 20 && rejected > 100, "exploration too small");
        System.out.printf("MODEL states=%d acceptedTransitions=%d rejectedTransitions=%d%n", seen.size(), legal, rejected);
    }
    private static void inventory() {
        var stock = new Inventory.Stock(10, 0, 0);
        for (long q : new long[]{1, 5, 9, 10}) {
            test("INV-reserve-" + q, () -> { var s=Inventory.reserve(stock,q); equal(10-q,s.available()); equal(q,s.reserved()); equal(10L,s.total()); });
            test("INV-release-" + q, () -> equal(stock, Inventory.release(Inventory.reserve(stock,q),q)));
            test("INV-commit-" + q, () -> { var s=Inventory.commit(Inventory.reserve(stock,q),q); equal(q,s.sold()); equal(0L,s.reserved()); equal(10L,s.total()); });
        }
        for (long q : new long[]{0,-1,Long.MIN_VALUE}) {
            test("INV-invalid-reserve-"+q, () -> reject(IllegalArgumentException.class, () -> Inventory.reserve(stock,q)));
            test("INV-invalid-release-"+q, () -> reject(IllegalArgumentException.class, () -> Inventory.release(stock,q)));
            test("INV-invalid-commit-"+q, () -> reject(IllegalArgumentException.class, () -> Inventory.commit(stock,q)));
        }
        test("INV-oversell", () -> reject(IllegalStateException.class, () -> Inventory.reserve(stock,11)));
        test("INV-release-missing", () -> reject(IllegalStateException.class, () -> Inventory.release(stock,1)));
        test("INV-commit-missing", () -> reject(IllegalStateException.class, () -> Inventory.commit(stock,1)));
        test("INV-negative-constructor", () -> reject(IllegalArgumentException.class, () -> new Inventory.Stock(-1,0,0)));
        test("INV-total-overflow", () -> reject(ArithmeticException.class, () -> new Inventory.Stock(Long.MAX_VALUE,1,0).total()));
        test("INV-random-conservation", () -> {
            Random random=new Random(21591); var s=new Inventory.Stock(1000,0,0);
            for(int i=0;i<2000;i++) {
                int op=random.nextInt(3); long q=random.nextInt(50)+1;
                if(op==0 && s.available()>=q) s=Inventory.reserve(s,q);
                else if(op==1 && s.reserved()>=q) s=Inventory.release(s,q);
                else if(op==2 && s.reserved()>=q) s=Inventory.commit(s,q);
                equal(1000L,s.total());
            }
        });
    }
    private static void payment() {
        for(long amount:new long[]{1,99,10_000,100_000_000_000L}) {
            test("PAY-approved-"+amount, () -> {var l=io.orderflow.domain.Payment.confirm(io.orderflow.domain.Payment.Ledger.open(amount),true); equal(amount,l.net());});
            test("PAY-declined-"+amount, () -> {var l=io.orderflow.domain.Payment.confirm(io.orderflow.domain.Payment.Ledger.open(amount),false); equal(0L,l.net());});
            test("PAY-uncertain-"+amount, () -> {var l=io.orderflow.domain.Payment.uncertain(io.orderflow.domain.Payment.Ledger.open(amount)); equal(0L,l.net()); equal(amount,io.orderflow.domain.Payment.confirm(l,true).net());});
            test("PAY-full-refund-"+amount, () -> {var l=io.orderflow.domain.Payment.confirm(io.orderflow.domain.Payment.Ledger.open(amount),true); equal(0L,io.orderflow.domain.Payment.refund(l,amount).net());});
        }
        var pending=io.orderflow.domain.Payment.Ledger.open(100); Supplier<io.orderflow.domain.Payment.Ledger> captured=()->io.orderflow.domain.Payment.confirm(pending,true);
        test("PAY-partial-refunds", () -> {var l=io.orderflow.domain.Payment.refund(captured.get(),30); equal(70L,l.net()); equal(0L,io.orderflow.domain.Payment.refund(l,70).net());});
        test("PAY-overrefund", () -> reject(IllegalArgumentException.class, () -> io.orderflow.domain.Payment.refund(captured.get(),101)));
        test("PAY-negative-refund", () -> reject(IllegalArgumentException.class, () -> io.orderflow.domain.Payment.refund(captured.get(),-1)));
        test("PAY-zero-refund", () -> reject(IllegalArgumentException.class, () -> io.orderflow.domain.Payment.refund(captured.get(),0)));
        test("PAY-capture-twice", () -> reject(IllegalStateException.class, () -> io.orderflow.domain.Payment.confirm(captured.get(),true)));
        test("PAY-refund-before-capture", () -> reject(IllegalStateException.class, () -> io.orderflow.domain.Payment.refund(pending,100)));
        test("PAY-refund-twice", () -> reject(IllegalStateException.class, () -> io.orderflow.domain.Payment.refund(io.orderflow.domain.Payment.refund(captured.get(),100),1)));
        test("PAY-uncertain-captured", () -> reject(IllegalStateException.class, () -> io.orderflow.domain.Payment.uncertain(captured.get())));
        test("PAY-zero-amount", () -> reject(IllegalArgumentException.class, () -> io.orderflow.domain.Payment.Ledger.open(0)));
        test("PAY-negative-amount", () -> reject(IllegalArgumentException.class, () -> io.orderflow.domain.Payment.Ledger.open(-1)));
        test("PAY-inconsistent-ledger", () -> reject(IllegalArgumentException.class, () -> new io.orderflow.domain.Payment.Ledger(100,50,0,io.orderflow.domain.Payment.Status.CAPTURED)));
        test("PAY-uncertain-decline", () -> equal(0L,io.orderflow.domain.Payment.confirm(io.orderflow.domain.Payment.uncertain(pending),false).net()));
    }
    private static void delivery() {
        for(io.orderflow.domain.Delivery d:io.orderflow.domain.Delivery.values()) {
            test("DEL-ship-"+d, () -> {if(d==io.orderflow.domain.Delivery.READY) equal(io.orderflow.domain.Delivery.SHIPPED,d.ship()); else reject(IllegalStateException.class,d::ship);});
            test("DEL-cancel-"+d, () -> {if(d==io.orderflow.domain.Delivery.READY) equal(io.orderflow.domain.Delivery.CANCELLED,d.cancel()); else reject(IllegalStateException.class,d::cancel);});
            test("DEL-deliver-"+d, () -> {if(d==io.orderflow.domain.Delivery.SHIPPED) equal(io.orderflow.domain.Delivery.DELIVERED,d.deliver()); else reject(IllegalStateException.class,d::deliver);});
        }
    }
    private static void request() {
        test("REQ-total", () -> equal(300L,new OrderRequest("alice","SKU-1",3,100).total()));
        test("REQ-max", () -> equal(100_000_000_000L,new OrderRequest("alice","SKU-1",1000,100_000_000).total()));
        for(int q:new int[]{0,-1,1001}) test("REQ-quantity-"+q, () -> reject(IllegalArgumentException.class, () -> new OrderRequest("alice","SKU",q,100)));
        for(long amount:new long[]{0,-1,100_000_001}) test("REQ-amount-"+amount, () -> reject(IllegalArgumentException.class, () -> new OrderRequest("alice","SKU",1,amount)));
        for(String invalid:new String[]{"","space key","?","a".repeat(65)}) {
            test("REQ-owner-invalid-"+invalid.length()+"-"+invalid.hashCode(), () -> reject(IllegalArgumentException.class, () -> new OrderRequest(invalid,"SKU",1,1)));
            test("REQ-key-invalid-"+invalid.length()+"-"+invalid.hashCode(), () -> reject(IllegalArgumentException.class, () -> OrderRequest.validateIdempotencyKey(invalid)));
        }
        test("REQ-fingerprint-stable", () -> equal(new OrderRequest("alice","SKU",1,1).fingerprint(),new OrderRequest("alice","SKU",1,1).fingerprint()));
        test("REQ-fingerprint-payload-change", () -> check(!new OrderRequest("alice","SKU",1,1).fingerprint().equals(new OrderRequest("alice","SKU",2,1).fingerprint()),"payload collision"));
        test("REQ-fingerprint-owner-change", () -> check(!new OrderRequest("alice","SKU",1,1).fingerprint().equals(new OrderRequest("bob","SKU",1,1).fingerprint()),"owner collision"));
        test("MSG-stable-child-id", () -> {var m=Message.root(UUID.randomUUID(),UUID.randomUUID(),"SKU",1,100);equal(m.next("RESERVE"),m.next("RESERVE"));});
        test("MSG-correlation-preserved", () -> {var m=Message.root(UUID.randomUUID(),UUID.randomUUID(),"SKU",1,100);equal(m.correlationId(),m.next("RESERVE").next("RESERVED").correlationId());});
        test("MSG-distinct-command-ids", () -> {var m=Message.root(UUID.randomUUID(),UUID.randomUUID(),"SKU",1,100);check(!m.next("RESERVE").id().equals(m.next("CAPTURE").id()),"same ID");});
        test("MSG-schema-rejected", () -> reject(IllegalArgumentException.class, () -> new Message(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"RESERVE","SKU",1,100,2)));
    }
    private static String xml(String value) { return value.replace("&","&amp;").replace("<","&lt;").replace("\"","&quot;").replace(">","&gt;"); }
    public static int run(Path output) throws Exception {
        RESULTS.clear();
        saga(); inventory(); payment(); delivery(); request();
        long failed=RESULTS.stream().filter(r->r.failure!=null).count();
        StringBuilder report=new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<testsuite name=\"OrderFlowDomain\" tests=\"").append(RESULTS.size()).append("\" failures=\"").append(failed).append("\">\n");
        for(Result r:RESULTS) {
            report.append("  <testcase classname=\"io.orderflow.domain.DomainVerification\" name=\"").append(xml(r.name)).append("\" time=\"").append(r.millis/1000.0).append("\">");
            if(r.failure!=null) report.append("<failure message=\"").append(xml(r.failure.toString())).append("\"/>"); report.append("</testcase>\n");
        }
        report.append("</testsuite>\n");
        Files.createDirectories(output.toAbsolutePath().getParent()); Files.writeString(output,report);
        System.out.printf("RESULT tests=%d passed=%d failed=%d%n",RESULTS.size(),RESULTS.size()-failed,failed);
        return Math.toIntExact(failed);
    }
    public static void main(String[] args) throws Exception { if(run(Path.of(args.length>0?args[0]:"reports/domain-tests.xml"))!=0) System.exit(1); }
}
