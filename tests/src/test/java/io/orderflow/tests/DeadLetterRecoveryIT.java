package io.orderflow.tests;

import io.orderflow.automation.FailureSimulationEngine;
import io.orderflow.automation.KafkaEventValidator.DeadLetterSource;
import io.orderflow.automation.ScenarioOrchestrator.OrderRef;
import org.testng.annotations.Test;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import static org.awaitility.Awaitility.await;
import static org.testng.Assert.*;
import static org.hamcrest.Matchers.*;

/** Only controlled outages of the local synthetic providers. */
public class DeadLetterRecoveryIT extends LabTest {
    private FailureSimulationEngine faults() {
        return new FailureSimulationEngine(Path.of(System.getProperty("orderflow.project", "..")));
    }

    private long number(Map<String,Object> row, String name) {
        return ((Number) row.get(name)).longValue();
    }

    private List<Map<String,Object>> records(String service, OrderRef order) {
        var response = ops.get("/api/recovery/" + service, Map.of("orderId", order.id()));
        response.then().statusCode(200);
        return response.jsonPath().getList("$");
    }

    private void awaitLedger(String service, OrderRef order) {
        await().atMost(Duration.ofSeconds(75)).until(() ->
                number(database.recovery(service, order.id()), "count") > 0);
    }

    private void awaitRecovered(String service, OrderRef order) {
        await().atMost(Duration.ofSeconds(75)).until(() -> {
            var row = database.recovery(service, order.id());
            long total = number(row, "count");
            return total > 0 && number(row, "recovered_count") == total
                    && number(row, "quarantined_count") == 0;
        });
    }

    private void verifyPayment(OrderRef order) {
        assertEquals(number(database.payment(order.id()), "captured"), order.input().amount());
        assertEquals(ops.get("/api/payments/" + order.id() + "/history").jsonPath()
                .getList("operation", String.class), List.of("CAPTURE", "RECONCILE"));
    }

    @Test(groups = "resilience")
    public void R16_reconciliationRecoversAfterBrokerRetryExhaustion() {
        var ref = new AtomicReference<OrderRef>();
        faults().withStopped("payment-provider", () -> {
            var order = create("SKU-1", 1, 101);
            ref.set(order);
            scenario.waitFor(order, "PAYMENT_UNCERTAIN");
            awaitLedger("payment", order);
            var row = records("payment", order).getFirst();
            assertEquals(row.get("messageType"), "RECONCILE");
            assertEquals(row.get("recoverable"), true);
            var deadLetters = kafka.awaitDeadLetter(DeadLetterSource.COMMANDS, order.id(),
                    order.correlation(), Set.of("RECONCILE"), Duration.ofSeconds(20));
            assertTrue(deadLetters.stream().anyMatch(x -> x.message().id().toString().equals(row.get("eventId"))));
            assertEquals(database.payment(order.id()).get("status"), "UNCERTAIN");
        });
        var order = ref.get();
        scenario.waitFor(order, "FULFILLING");
        awaitRecovered("payment", order);
        verifyPayment(order);
    }

    @Test(groups = "resilience")
    public void R17_notificationDeliveryRetriesWithoutBlockingOrder() {
        var ref = new AtomicReference<OrderRef>();
        faults().withStopped("notification-provider", () -> {
            var order = ready();
            ref.set(order);
            awaitLedger("notification", order);
            assertEquals(number(database.notifications(order.id()), "count"), 0L);
            var row = records("notification", order).getFirst();
            String type = row.get("messageType").toString();
            assertTrue(type.startsWith("ORDER_STATUS_"));
            var deadLetters = kafka.awaitDeadLetter(DeadLetterSource.EVENTS, order.id(),
                    order.correlation(), Set.of(type), Duration.ofSeconds(20));
            assertTrue(deadLetters.stream().anyMatch(x -> x.message().id().toString().equals(row.get("eventId"))));
        });
        var order = ref.get();
        await().atMost(Duration.ofSeconds(75)).until(() ->
                ops.get("/api/notifications/" + order.id()).jsonPath()
                        .getList("event_type", String.class).contains("ORDER_STATUS_FULFILLING"));
        awaitRecovered("notification", order);
        var counts = database.notifications(order.id());
        assertEquals(number(counts, "count"), number(counts, "distinct_count"));
        alice.get("/api/orders/" + order.id()).then().statusCode(200)
                .body("state.status", equalTo("FULFILLING"));
    }

    @Test(groups = "resilience")
    public void R18_exhaustedRecoveryRequiresExplicitOperatorRetry() {
        var ref = new AtomicReference<OrderRef>();
        var recoveryId = new AtomicReference<Long>();
        faults().withStopped("payment-provider", () -> {
            var order = create("SKU-1", 1, 103);
            ref.set(order);
            scenario.waitFor(order, "PAYMENT_UNCERTAIN");
            await().atMost(Duration.ofSeconds(150)).pollInterval(Duration.ofSeconds(1)).until(() ->
                    number(database.recovery("payment", order.id()), "quarantined_count") == 1L);
            var row = records("payment", order).getFirst();
            assertEquals(row.get("status"), "QUARANTINED");
            assertEquals(((Number) row.get("attempts")).intValue(), 5);
            assertEquals(((Number) row.get("manualRequeues")).intValue(), 0);
            recoveryId.set(((Number) row.get("id")).longValue());
            assertEquals(database.payment(order.id()).get("status"), "UNCERTAIN");
        });
        var order = ref.get();
        var retryPath = "/api/recovery/payment/" + recoveryId.get() + "/retry";
        assertEquals(records("payment", order).getFirst().get("status"), "QUARANTINED");
        ops.post(retryPath).then().statusCode(202)
                .body("manualRequeues", equalTo(1)).body("status", equalTo("PENDING"));
        scenario.waitFor(order, "FULFILLING");
        awaitRecovered("payment", order);
        verifyPayment(order);
        ops.post(retryPath).then().statusCode(409);
    }

    @Test(groups = "auth")
    public void A12_recoveryOperationsRequireOpsIdentity() {
        var query = Map.of("orderId", UUID.randomUUID());
        anonymous.get("/api/recovery/payment", query).then().statusCode(401);
        alice.get("/api/recovery/payment", query).then().statusCode(403);
        alice.post("/api/recovery/payment/1/retry").then().statusCode(403);
        ops.get("/api/recovery/payment", query).then().statusCode(200).body("$", hasSize(0));
        ops.post("/api/recovery/payment/9223372036854775807/retry").then().statusCode(404);
    }
}
