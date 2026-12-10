package io.orderflow.tests;

import io.orderflow.automation.ScenarioOrchestrator.OrderRef;
import org.testng.annotations.Test;
import java.time.Duration;
import java.util.*;
import static org.testng.Assert.*;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.*;

/** Financial and stock invariants checked across authoritative data stores. */
public class FinancialDataIT extends LabTest {
    private record Stock(long available,long reserved,long sold){long total(){return available+reserved+sold;}}
    private Stock stock(String sku){
        var r=ops.get("/api/inventory/stock/"+sku);r.then().statusCode(200);
        return new Stock(r.jsonPath().getLong("available"),r.jsonPath().getLong("reserved"),r.jsonPath().getLong("sold"));
    }
    private List<String> paymentHistory(OrderRef r){return ops.get("/api/payments/"+r.id()+"/history").jsonPath().getList("operation",String.class);}
    private List<String> deliveryHistory(OrderRef r){return ops.get("/api/deliveries/"+r.id()+"/history").jsonPath().getList("status",String.class);}
    @Test(groups="data") public void D06_reservationAndCancellationConserveStock(){
        var before=stock("SKU-LOW");var r=create("SKU-LOW",2,123);scenario.waitFor(r,"FULFILLING");
        var held=stock("SKU-LOW");assertEquals(held.total(),before.total());assertEquals(held.available(),before.available()-2);assertEquals(held.reserved(),before.reserved()+2);
        scenario.cancelAndWait(r);assertEquals(stock("SKU-LOW"),before);
    }
    @Test(groups="data") public void D07_shipmentMovesReservedUnitsIntoSoldExactlyOnce(){
        var before=stock("SKU-1");var r=create("SKU-1",2,131);scenario.shipAndDeliver(r);
        await().atMost(Duration.ofSeconds(30)).until(()->"COMMITTED".equals(database.reservation(r.id()).get("status")));
        var after=stock("SKU-1");assertEquals(after.total(),before.total());assertEquals(after.available(),before.available()-2);assertEquals(after.reserved(),before.reserved());assertEquals(after.sold(),before.sold()+2);
    }
    @Test(groups="data") public void D08_refundHasOneFinancialHistoryEntry(){
        var r=ready();scenario.cancelAndWait(r);assertEquals(paymentHistory(r),List.of("CAPTURE","REFUND"));database.assertCancelled(r.id());
    }
    @Test(groups="data") public void D09_completedDeliveryHistoryMatchesTerminalState(){
        var r=ready();scenario.shipAndDeliver(r);assertEquals(deliveryHistory(r),List.of("READY","SHIPPED","DELIVERED"));assertEquals(database.delivery(r.id()).get("status"),"DELIVERED");
    }
    @Test(groups="data") public void D10_cancelledDeliveryRetainsAuditHistory(){
        var r=ready();scenario.cancelAndWait(r);assertEquals(deliveryHistory(r),List.of("READY","CANCELLED"));assertEquals(database.delivery(r.id()).get("status"),"CANCELLED");
    }
    @Test(groups="data") public void D11_rejectedReservationCannotCreateDeliveryOrReduceStock(){
        var before=stock("SKU-EMPTY");var r=create("SKU-EMPTY",2,100);scenario.waitFor(r,"FAILED");
        assertEquals(stock("SKU-EMPTY"),before);assertTrue(database.delivery(r.id()).isEmpty());
        assertEquals(database.reservation(r.id()).get("status"),"REJECTED");
    }
    @Test(groups="data") public void D12_paginatedResultsDoNotRepeatOrderIdentifiers(){
        ready();ready();ready();
        var first=alice.get("/api/orders",Map.of("limit",2,"offset",0));var second=alice.get("/api/orders",Map.of("limit",2,"offset",2));
        first.then().statusCode(200);second.then().statusCode(200);var a=first.jsonPath().getList("id",String.class);var b=second.jsonPath().getList("id",String.class);
        assertEquals(a.size(),2);assertFalse(b.isEmpty());assertTrue(Collections.disjoint(a,b));
    }
    @Test(groups="data") public void D13_cancelledApiProjectionMatchesAuthoritativeOrder(){
        var r=ready();scenario.cancelAndWait(r);var api=alice.get("/api/orders/"+r.id());api.then().statusCode(200);
        var stored=database.order(r.id());for(String field:List.of("status","reservation","payment","delivery"))assertEquals(api.jsonPath().getString("state."+field),stored.get(field));
        assertEquals(api.jsonPath().getLong("version"),((Number)stored.get("version")).longValue());
    }
    @Test(groups="data") public void D14_reconciledPaymentAndRefundBalance(){
        var r=create("SKU-1",1,17);scenario.waitFor(r,"FULFILLING");scenario.cancelAndWait(r);
        assertEquals(paymentHistory(r),List.of("CAPTURE","RECONCILE","REFUND"));var p=database.payment(r.id());
        assertEquals(((Number)p.get("captured")).longValue(),17L);assertEquals(((Number)p.get("refunded")).longValue(),17L);
    }
    @Test(groups="data") public void D15_independentLedgersCannotCrossAllocateRefunds(){
        var a=create("SKU-1",1,101);var b=create("SKU-1",1,199);scenario.waitFor(a,"FULFILLING");scenario.waitFor(b,"FULFILLING");scenario.cancelAndWait(a);
        assertEquals(((Number)database.payment(a.id()).get("refunded")).longValue(),101L);assertEquals(((Number)database.payment(b.id()).get("captured")).longValue(),199L);
        assertEquals(((Number)database.payment(b.id()).get("refunded")).longValue(),0L);assertEquals(database.payment(b.id()).get("status"),"CAPTURED");
    }
}
