package io.orderflow.tests;
import org.testng.annotations.*;
import java.util.*;
import java.time.Duration;
import java.util.concurrent.*;
import static org.testng.Assert.*;
import static org.hamcrest.Matchers.*;
import static org.awaitility.Awaitility.await;
public class WorkflowIT extends LabTest {
    @Test(groups="e2e") public void E01_happyPathDelivery(){var r=ready();scenario.shipAndDeliver(r);await().atMost(Duration.ofSeconds(30)).until(()->"COMMITTED".equals(database.reservation(r.id()).get("status")));assertEquals(database.payment(r.id()).get("status"),"CAPTURED");}
    @Test(groups="e2e") public void E02_paidCancellationCompensates(){var r=ready();scenario.cancelAndWait(r);scenario.assertCompensated(r);database.assertCancelled(r.id());}
    @Test(groups="e2e") public void E03_declinedPaymentReleasesStock(){var r=create("SKU-1",1,13);scenario.waitFor(r,"FAILED");ops.get("/api/inventory/reservations/"+r.id()).then().statusCode(200).body("status",equalTo("RELEASED"));ops.get("/api/payments/"+r.id()).then().statusCode(200).body("status",equalTo("DECLINED"));}
    @Test(groups="e2e") public void E04_uncertainPaymentReconciled(){var r=create("SKU-1",1,17);scenario.waitFor(r,"FULFILLING");var h=alice.get("/api/orders/"+r.id()+"/history");h.then().statusCode(200).body("event_type",hasItem("PAYMENT_UNCERTAIN")).body("event_type",hasItem("PAYMENT_CAPTURED"));assertEquals(ops.get("/api/payments/"+r.id()).jsonPath().getLong("captured"),17L);}
    @Test(groups="e2e") public void E05_emptyInventoryNoPayment(){var r=create("SKU-EMPTY",1,100);scenario.waitFor(r,"FAILED");ops.get("/api/payments/"+r.id()).then().statusCode(404);ops.get("/api/inventory/reservations/"+r.id()).then().statusCode(200).body("status",equalTo("REJECTED"));}
    @Test(groups="e2e") public void E06_unknownSkuRejected(){var r=create("UNKNOWN-SKU",1,100);scenario.waitFor(r,"FAILED");ops.get("/api/payments/"+r.id()).then().statusCode(404);}
    @Test(groups="e2e") public void E07_cancelImmediately(){var r=create(data.ordinary());scenario.cancelAndWait(r);database.assertCancelled(r.id());}
    @Test(groups="e2e") public void E08_cancelDuringUncertainty(){var r=create("SKU-1",1,17);await().atMost(Duration.ofSeconds(35)).until(()->{var p=ops.get("/api/payments/"+r.id());return p.statusCode()==200&&Set.of("UNCERTAIN","CAPTURED").contains(p.jsonPath().getString("status"));});scenario.cancelAndWait(r);database.assertCancelled(r.id());}
    @Test(groups="e2e") public void E09_shipCancelRace() throws Exception {
        var r=ready();try(var pool=Executors.newVirtualThreadPerTaskExecutor()){
            var ship=pool.submit(()->ops.post("/api/deliveries/"+r.id()+"/ship").statusCode());var cancel=pool.submit(()->alice.post("/api/orders/"+r.id()+"/cancel").statusCode());
            assertTrue(Set.of(200,409).contains(ship.get(20,TimeUnit.SECONDS)));assertTrue(Set.of(202,409).contains(cancel.get(20,TimeUnit.SECONDS)));
        }
        String state=scenario.waitFor(r,"CANCELLED","SHIPPED").jsonPath().getString("state.status");if(state.equals("CANCELLED"))database.assertCancelled(r.id());else assertEquals(database.payment(r.id()).get("status"),"CAPTURED");
    }
    @Test(groups="integration") public void I01_grpcMatchesRest(){var rest=alice.get("/api/inventory/stock/SKU-1");var grpc=alice.get("/api/orders/availability/SKU-1");rest.then().statusCode(200);grpc.then().statusCode(200);for(String field:List.of("available","reserved","sold"))assertEquals(grpc.jsonPath().getLong(field),rest.jsonPath().getLong(field));}
    @Test(groups="integration") public void I02_grpcMissingSku(){alice.get("/api/orders/availability/UNKNOWN-SKU").then().statusCode(404);}
    @Test(groups="integration") public void I03_catalogCacheConsistency(){var r=alice.get("/api/inventory/catalog/SKU-1");r.then().statusCode(200);alice.get("/api/inventory/catalog/SKU-1").then().statusCode(200).body("name",equalTo(r.jsonPath().getString("name")));}
    @Test(groups="integration") public void I04_concurrentIdempotentCreate() throws Exception {
        var input=data.ordinary();List<Future<io.restassured.response.Response>> futures=new ArrayList<>();try(var pool=Executors.newVirtualThreadPerTaskExecutor()){
            for(int i=0;i<8;i++)futures.add(pool.submit(()->alice.post("/api/orders",input.body(),input.key(),input.correlation())));
            int created=0;Set<String> ids=new HashSet<>();for(var f:futures){var response=f.get(20,TimeUnit.SECONDS);assertTrue(Set.of(200,201).contains(response.statusCode()));if(response.statusCode()==201)created++;ids.add(response.jsonPath().getString("id"));}
            assertEquals(ids.size(),1);assertEquals(created,1);var ref=new io.orderflow.automation.ScenarioOrchestrator.OrderRef(UUID.fromString(ids.iterator().next()),input.correlation(),input);track(ref);scenario.waitFor(ref,"FULFILLING");
            assertEquals(database.payment(ref.id()).get("captured"),input.amount());
        }
    }
    @Test(groups="integration") public void I05_competingReservations() throws Exception {
        var before=ops.get("/api/inventory/stock/SKU-LOW").jsonPath().getLong("available");assertEquals(before,10L,"Fresh or cleaned lab is required");
        List<io.orderflow.automation.ScenarioOrchestrator.OrderRef> refs=new ArrayList<>();try(var pool=Executors.newVirtualThreadPerTaskExecutor()){
            var one=pool.submit(()->scenario.create(data.order("SKU-LOW",7,100)));var two=pool.submit(()->scenario.create(data.order("SKU-LOW",7,100)));refs.add(one.get(20,TimeUnit.SECONDS));refs.add(two.get(20,TimeUnit.SECONDS));}
        refs.forEach(this::track);List<String> states=new ArrayList<>();for(var r:refs)states.add(scenario.waitFor(r,"FULFILLING","FAILED").jsonPath().getString("state.status"));assertEquals(Collections.frequency(states,"FULFILLING"),1);assertEquals(Collections.frequency(states,"FAILED"),1);assertEquals(ops.get("/api/inventory/stock/SKU-LOW").jsonPath().getLong("available"),3L);
    }
    @Test(groups="async") public void K01_happyPathEvents(){var r=ready();var events=kafka.await(r.id(),r.correlation(),Set.of("RESERVED","PAYMENT_CAPTURED","DELIVERY_READY"),Duration.ofSeconds(30));kafka.assertBefore(events,"RESERVED","PAYMENT_CAPTURED");kafka.assertBefore(events,"PAYMENT_CAPTURED","DELIVERY_READY");}
    @Test(groups="async") public void K02_compensationEvents(){var r=ready();scenario.cancelAndWait(r);var events=kafka.await(r.id(),r.correlation(),Set.of("DELIVERY_CANCELLED","PAYMENT_REFUNDED","RESERVATION_RELEASED"),Duration.ofSeconds(30));kafka.assertBefore(events,"DELIVERY_CANCELLED","PAYMENT_REFUNDED");kafka.assertBefore(events,"PAYMENT_REFUNDED","RESERVATION_RELEASED");}
    @Test(groups="async") public void K03_uncertainEventPrecedesConfirmation(){var r=create("SKU-1",1,17);scenario.waitFor(r,"FULFILLING");var events=kafka.await(r.id(),r.correlation(),Set.of("PAYMENT_UNCERTAIN","PAYMENT_CAPTURED"),Duration.ofSeconds(30));kafka.assertBefore(events,"PAYMENT_UNCERTAIN","PAYMENT_CAPTURED");}
    @Test(groups="async") public void K04_failedOrderEvents(){var r=create("SKU-1",1,13);scenario.waitFor(r,"FAILED");var events=kafka.await(r.id(),r.correlation(),Set.of("PAYMENT_DECLINED","RESERVATION_RELEASED","ORDER_STATUS_FAILED"),Duration.ofSeconds(30));kafka.assertBefore(events,"PAYMENT_DECLINED","RESERVATION_RELEASED");kafka.assertBefore(events,"RESERVATION_RELEASED","ORDER_STATUS_FAILED");}
    @Test(groups="async") public void K05_notificationProjection(){var r=ready();await().atMost(Duration.ofSeconds(30)).until(()->ops.get("/api/notifications/"+r.id()).jsonPath().getList("event_type").contains("ORDER_STATUS_FULFILLING"));var n=database.notifications(r.id());assertEquals(n.get("count"),n.get("distinct_count"));}
    @Test(groups="data") public void D01_paidLedgerMatchesOrder(){var r=ready();var p=database.payment(r.id());assertEquals(((Number)p.get("requested")).longValue(),r.input().amount());assertEquals(((Number)p.get("captured")).longValue(),r.input().amount());assertEquals(((Number)p.get("refunded")).longValue(),0L);}
    @Test(groups="data") public void D02_heldReservationMatchesQuantity(){var r=ready();var s=database.reservation(r.id());assertEquals(s.get("sku"),r.input().sku());assertEquals(((Number)s.get("quantity")).intValue(),r.input().quantity());assertEquals(s.get("status"),"HELD");}
    @Test(groups="data") public void D03_cancellationHasNoResidualEffects(){var r=ready();scenario.cancelAndWait(r);database.assertCancelled(r.id());}
    @Test(groups="data") public void D04_orderHistoryVersionMonotonic(){var r=ready();scenario.cancelAndWait(r);var versions=alice.get("/api/orders/"+r.id()+"/history").jsonPath().getList("version",Long.class);for(int i=0;i<versions.size();i++)assertEquals(versions.get(i).longValue(),i+1L);assertEquals(((Number)database.order(r.id()).get("version")).longValue(),versions.size());}
    @Test(groups="data") public void D05_terminalFailureUnpaid(){var r=create("SKU-1",1,13);scenario.waitFor(r,"FAILED");var p=database.payment(r.id());assertEquals(p.get("status"),"DECLINED");assertEquals(((Number)p.get("captured")).longValue(),0L);assertEquals(database.reservation(r.id()).get("status"),"RELEASED");}
}
