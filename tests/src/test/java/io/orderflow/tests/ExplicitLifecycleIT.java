package io.orderflow.tests;

import io.orderflow.automation.FailureSimulationEngine;
import io.orderflow.automation.ScenarioOrchestrator.OrderRef;
import org.testng.annotations.Test;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import static org.awaitility.Awaitility.await;
import static org.testng.Assert.*;
import static org.hamcrest.Matchers.*;

public class ExplicitLifecycleIT extends LabTest {
    @Test(groups = "data")
    public void D21_createdAndReservedAreCommittedHistoryStates() {
        var order = ready();
        var history = alice.get("/api/orders/" + order.id() + "/history");
        history.then().statusCode(200);
        assertEquals(history.jsonPath().getList("status", String.class),
                List.of("CREATED", "RESERVATION_PENDING", "RESERVED", "PAYMENT_PENDING",
                        "PAID", "FULFILLING"));
        assertEquals(history.jsonPath().getList("version", Long.class),
                List.of(1L, 2L, 3L, 4L, 5L, 6L));
    }

    @Test(groups = "async")
    public void K21_createdAndReservedArePublishedInCausalOrder() {
        var order = ready();
        var types = List.of("ORDER_STATUS_CREATED", "ORDER_STATUS_RESERVATION_PENDING",
                "ORDER_STATUS_RESERVED", "ORDER_STATUS_PAYMENT_PENDING", "ORDER_STATUS_FULFILLING");
        var observed = kafka.await(order.id(), order.correlation(), Set.copyOf(types), Duration.ofSeconds(30));
        for (int i = 0; i < types.size() - 1; i++) {
            kafka.assertBefore(observed, types.get(i), types.get(i+1));
        }
    }

    @Test(groups = "resilience")
    public void R19_cancelCommittedCreatedOrderBeforeKafkaStart() {
        var ref = new AtomicReference<OrderRef>();
        new FailureSimulationEngine(Path.of(System.getProperty("orderflow.project", "..")))
                .withStopped("kafka", () -> {
                    var order = create(data.ordinary());
                    ref.set(order);
                    alice.get("/api/orders/" + order.id()).then().statusCode(200)
                            .body("state.status", equalTo("CREATED"));
                    alice.post("/api/orders/" + order.id() + "/cancel").then().statusCode(202)
                            .body("state.status", equalTo("CANCELLED"));
                    assertTrue(database.reservation(order.id()).isEmpty());
                    assertTrue(database.payment(order.id()).isEmpty());
                });
        var order = ref.get();
        await().atMost(Duration.ofSeconds(60)).until(() ->
                ((Number)database.orderStartInbox(order.id()).get("count")).longValue() == 1L);
        database.assertCancelled(order.id());
        assertTrue(database.reservation(order.id()).isEmpty());
        assertTrue(database.payment(order.id()).isEmpty());
        assertEquals(alice.get("/api/orders/" + order.id() + "/history").jsonPath()
                .getList("status", String.class), List.of("CREATED", "CANCELLED"));
    }
}
