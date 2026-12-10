package io.orderflow.tests;

import io.orderflow.automation.ScenarioOrchestrator.OrderRef;
import org.testng.annotations.Test;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import static org.testng.Assert.*;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.*;

/** Business-level acceptance scenarios; each case owns a separate order. */
public class AdvancedLifecycleIT extends LabTest {
    private String orderPath(OrderRef r){return "/api/orders/"+r.id();}
    private String paymentPath(OrderRef r){return "/api/payments/"+r.id();}
    private String deliveryPath(OrderRef r){return "/api/deliveries/"+r.id();}
    private long captured(OrderRef r){return ops.get(paymentPath(r)).jsonPath().getLong("captured");}

    @Test(groups="e2e") public void E10_declinedOrderDoesNotBlockNextOrder(){
        var failed=create("SKU-1",1,13);scenario.waitFor(failed,"FAILED");
        var successful=ready();assertNotEquals(successful.id(),failed.id());
        assertEquals(captured(successful),successful.input().amount());
        assertEquals(captured(failed),0L);
    }

    @Test(groups="e2e") public void E11_replayAfterCancellationDoesNotReopenOrder(){
        var input=data.ordinary();var r=create(input);scenario.waitFor(r,"FULFILLING");scenario.cancelAndWait(r);
        alice.post("/api/orders",input.body(),input.key(),input.correlation()).then().statusCode(200)
                .body("id",equalTo(r.id().toString())).body("state.status",equalTo("CANCELLED"));
        database.assertCancelled(r.id());
    }

    @Test(groups="e2e") public void E12_concurrentCancellationHasOneRefund() throws Exception {
        var r=ready();try(var pool=Executors.newVirtualThreadPerTaskExecutor()){
            List<Future<Integer>> calls=new ArrayList<>();
            for(int i=0;i<5;i++)calls.add(pool.submit(()->alice.post(orderPath(r)+"/cancel").statusCode()));
            for(var call:calls)assertEquals(call.get(20,TimeUnit.SECONDS).intValue(),202);
        }
        scenario.waitFor(r,"CANCELLED");database.assertCancelled(r.id());
        assertEquals(ops.get(paymentPath(r)+"/history").jsonPath().getList("operation",String.class),List.of("CAPTURE","REFUND"));
    }

    @Test(groups="e2e") public void E13_cancelOneOrderWithoutAffectingOtherSku(){
        var a=create("SKU-1",2,151);var b=create("SKU-LOW",1,203);
        scenario.waitFor(a,"FULFILLING");scenario.waitFor(b,"FULFILLING");scenario.cancelAndWait(a);
        database.assertCancelled(a.id());alice.get(orderPath(b)).then().statusCode(200).body("state.status",equalTo("FULFILLING"));
        assertEquals(captured(b),203L);assertEquals(database.reservation(b.id()).get("status"),"HELD");
    }

    @Test(groups="e2e") public void E14_exactRemainingStockAndFollowingRejection(){
        long available=ops.get("/api/inventory/stock/SKU-LOW").jsonPath().getLong("available");
        assertTrue(available>0&&available<=1000);
        var held=create("SKU-LOW",Math.toIntExact(available),100);scenario.waitFor(held,"FULFILLING");
        var rejected=create("SKU-LOW",1,100);scenario.waitFor(rejected,"FAILED");
        ops.get(paymentPath(rejected)).then().statusCode(404);
        scenario.cancelAndWait(held);
        assertEquals(ops.get("/api/inventory/stock/SKU-LOW").jsonPath().getLong("available"),available);
    }

    @Test(groups="e2e") public void E15_repeatedShipmentCannotCommitStockTwice(){
        var r=ready();ops.post(deliveryPath(r)+"/ship").then().statusCode(200);scenario.waitFor(r,"SHIPPED");
        ops.post(deliveryPath(r)+"/ship").then().statusCode(409);
        await().atMost(Duration.ofSeconds(30)).until(()->"COMMITTED".equals(database.reservation(r.id()).get("status")));
        assertEquals(ops.get(deliveryPath(r)+"/history").jsonPath().getList("status",String.class),List.of("READY","SHIPPED"));
        ops.post(deliveryPath(r)+"/deliver").then().statusCode(200);scenario.waitFor(r,"DELIVERED");
    }

    @Test(groups="e2e") public void E16_repeatedDeliveryPreservesTerminalState(){
        var r=ready();scenario.shipAndDeliver(r);
        ops.post(deliveryPath(r)+"/deliver").then().statusCode(409);
        alice.get(orderPath(r)).then().statusCode(200).body("state.status",equalTo("DELIVERED"));
        assertEquals(ops.get(deliveryPath(r)+"/history").jsonPath().getList("status",String.class),List.of("READY","SHIPPED","DELIVERED"));
    }

    @Test(groups="e2e") public void E17_conflictingPriceReplayCannotChangeCapturedAmount(){
        var input=data.ordinary();var r=create(input);scenario.waitFor(r,"FULFILLING");
        alice.post("/api/orders",Map.of("sku",input.sku(),"quantity",input.quantity(),"unitPrice",input.unitPrice()+1),input.key(),input.correlation()).then().statusCode(409);
        assertEquals(captured(r),input.amount());
        assertEquals(alice.get(orderPath(r)).jsonPath().getLong("unitPrice"),input.unitPrice());
    }

    @Test(groups="e2e") public void E18_multiItemDeliveryReconcilesOrderAndPayment(){
        var r=create("SKU-1",4,125);scenario.shipAndDeliver(r);
        var delivery=ops.get(deliveryPath(r));delivery.then().statusCode(200).body("quantity",equalTo(4)).body("amount",equalTo(500));
        assertEquals(captured(r),500L);assertEquals(database.payment(r.id()).get("refunded"),0L);
    }

    @Test(groups="e2e") public void E19_samePayloadDifferentKeysAreIndependentOrders(){
        var a=create("SKU-1",1,211);var b=create("SKU-1",1,211);
        assertNotEquals(a.id(),b.id());scenario.waitFor(a,"FULFILLING");scenario.waitFor(b,"FULFILLING");
        scenario.cancelAndWait(a);assertEquals(captured(b),211L);
        scenario.cancelAndWait(b);database.assertCancelled(a.id());database.assertCancelled(b.id());
    }

    @Test(groups="e2e") public void E20_deliveredOrderCannotBeRefundedByCancellation(){
        var r=ready();scenario.shipAndDeliver(r);alice.post(orderPath(r)+"/cancel").then().statusCode(409);
        assertEquals(captured(r),r.input().amount());assertEquals(database.payment(r.id()).get("refunded"),0L);
        assertEquals(database.delivery(r.id()).get("status"),"DELIVERED");
    }
}
