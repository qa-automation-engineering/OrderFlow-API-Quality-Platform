package io.orderflow.tests;

import io.orderflow.automation.FailureSimulationEngine;
import io.orderflow.automation.ScenarioOrchestrator.OrderRef;
import org.testng.annotations.Test;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.testng.Assert.*;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.*;

/** Disruptions are restricted to services of the repository's own Docker Compose lab. */
public class RecoveryIT extends LabTest {
    private FailureSimulationEngine faults(){return new FailureSimulationEngine(Path.of(System.getProperty("orderflow.project","..")));}
    private void available(String path){
        await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions().until(()->ops.get(path).statusCode()==200);
    }
    private void orderAvailable(OrderRef r){
        await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions().until(()->alice.get("/api/orders/"+r.id()).statusCode()==200);
    }
    @Test(groups="resilience") public void R05_inventoryOutageDefersReservation(){
        AtomicReference<OrderRef> ref=new AtomicReference<>();
        faults().withStopped("inventory",()->{ref.set(create(data.ordinary()));scenario.waitFor(ref.get(),"RESERVATION_PENDING");assertTrue(database.payment(ref.get().id()).isEmpty());});
        scenario.waitFor(ref.get(),"FULFILLING");
    }
    @Test(groups="resilience") public void R06_deliveryOutageRetainsCapturedPayment(){
        AtomicReference<OrderRef> ref=new AtomicReference<>();
        faults().withStopped("delivery",()->{ref.set(create(data.ordinary()));scenario.waitFor(ref.get(),"PAID");assertEquals(database.payment(ref.get().id()).get("status"),"CAPTURED");assertTrue(database.delivery(ref.get().id()).isEmpty());});
        scenario.waitFor(ref.get(),"FULFILLING");scenario.cancelAndWait(ref.get());database.assertCancelled(ref.get().id());
    }
    @Test(groups="resilience") public void R07_notificationOutageDoesNotBlockOrder(){
        AtomicReference<OrderRef> ref=new AtomicReference<>();
        faults().withStopped("notification",()->{ref.set(ready());assertEquals(database.notifications(ref.get().id()).get("count"),0L);});
        String path="/api/notifications/"+ref.get().id();available(path);
        await().atMost(Duration.ofSeconds(45)).until(()->ops.get(path).jsonPath().getList("event_type").contains("ORDER_STATUS_FULFILLING"));
        var n=database.notifications(ref.get().id());assertEquals(n.get("count"),n.get("distinct_count"));
    }
    @Test(groups="resilience") public void R08_orderRestartPreservesBusinessProjection(){
        var r=ready();var before=database.order(r.id());faults().restart("order");orderAvailable(r);
        var after=database.order(r.id());assertEquals(after,before);alice.get("/api/orders/"+r.id()).then().statusCode(200).body("state.status",equalTo("FULFILLING"));
    }
    @Test(groups="resilience") public void R09_inventoryRestartPreservesHeldReservation(){
        var r=ready();var before=database.reservation(r.id());faults().restart("inventory");available("/api/inventory/reservations/"+r.id());
        assertEquals(database.reservation(r.id()),before);scenario.cancelAndWait(r);database.assertCancelled(r.id());
    }
    @Test(groups="resilience") public void R10_paymentRestartPreservesLedgerAndRefundability(){
        var r=ready();var before=database.payment(r.id());faults().restart("payment");available("/api/payments/"+r.id());
        assertEquals(database.payment(r.id()),before);scenario.cancelAndWait(r);database.assertCancelled(r.id());
    }
    @Test(groups="resilience") public void R11_notificationRestartPreservesProjectionIdentity(){
        var r=ready();String path="/api/notifications/"+r.id();
        await().atMost(Duration.ofSeconds(30)).until(()->ops.get(path).jsonPath().getList("event_type").contains("ORDER_STATUS_FULFILLING"));
        List<String> before=ops.get(path).jsonPath().getList("event_id",String.class);
        faults().restart("notification");available(path);
        var after=ops.get(path).jsonPath().getList("event_id",String.class);assertTrue(after.containsAll(before));assertEquals(new HashSet<>(after).size(),after.size());
    }
    @Test(groups="resilience") public void R12_shipmentDuringOrderOutageReconcilesOnRecovery(){
        var r=ready();faults().withStopped("order",()->{
            ops.post("/api/deliveries/"+r.id()+"/ship").then().statusCode(200);
            assertEquals(database.delivery(r.id()).get("status"),"SHIPPED");
        });
        orderAvailable(r);scenario.waitFor(r,"SHIPPED");
        await().atMost(Duration.ofSeconds(45)).until(()->"COMMITTED".equals(database.reservation(r.id()).get("status")));
    }
    @Test(groups="resilience") public void R13_inventoryOutageDuringCancellationDefersCompletion(){
        var r=ready();faults().withStopped("inventory",()->{
            alice.post("/api/orders/"+r.id()+"/cancel").then().statusCode(202);
            await().atMost(Duration.ofSeconds(45)).until(()->"REFUNDED".equals(database.payment(r.id()).get("status")));
            assertEquals(database.order(r.id()).get("status"),"CANCELLATION_PENDING");
            assertEquals(database.reservation(r.id()).get("status"),"HELD");
        });scenario.waitFor(r,"CANCELLED");database.assertCancelled(r.id());
    }
    @Test(groups="resilience") public void R14_paymentOutageDuringCancellationDefersRefund(){
        var r=ready();faults().withStopped("payment",()->{
            alice.post("/api/orders/"+r.id()+"/cancel").then().statusCode(202);
            await().atMost(Duration.ofSeconds(45)).until(()->"CANCELLED".equals(database.delivery(r.id()).get("status")));
            assertEquals(database.payment(r.id()).get("status"),"CAPTURED");
            assertEquals(database.order(r.id()).get("status"),"CANCELLATION_PENDING");
        });scenario.waitFor(r,"CANCELLED");database.assertCancelled(r.id());
    }
    @Test(groups="resilience") public void R15_brokerOutageDuringCancellationRetainsDurableIntent(){
        var r=ready();faults().withStopped("kafka",()->{
            alice.post("/api/orders/"+r.id()+"/cancel").then().statusCode(202);
            assertEquals(database.order(r.id()).get("status"),"CANCELLATION_PENDING");
            assertEquals(database.payment(r.id()).get("status"),"CAPTURED");
        });scenario.waitFor(r,"CANCELLED");database.assertCancelled(r.id());
    }
}
