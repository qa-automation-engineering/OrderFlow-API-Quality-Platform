package io.orderflow.tests;

import org.testng.annotations.Test;
import java.time.Duration;
import java.util.*;
import static org.testng.Assert.*;
import static org.hamcrest.Matchers.*;
import static org.awaitility.Awaitility.await;

/** Operational read models: owner scoping, pagination, aggregate reconciliation and projections. */
public class OperationalQueriesIT extends LabTest {
    @Test(groups="functional") public void F27_quoteIsNonMutatingAndUsesInventory(){
        var input=data.order("SKU-1",3,123);
        var before=alice.get("/api/orders/summary").asString();
        var q=alice.post("/api/orders/quote",input.body(),null,input.correlation());
        q.then().statusCode(200).body("sku",equalTo("SKU-1")).body("quantity",equalTo(3))
            .body("unitPrice",equalTo(123)).body("total",equalTo(369)).body("sufficient",equalTo(true));
        assertEquals(alice.get("/api/orders/summary").asString(),before);
        alice.post("/api/orders/quote",data.order("SKU-EMPTY",1,100).body(),null,UUID.randomUUID())
            .then().statusCode(200).body("sufficient",equalTo(false));
    }
    @Test(groups="functional") public void F28_searchReturnsOwnerAndStatusScopedOrders(){
        var r=ready();
        var filter=Map.of("status","FULFILLING","limit",100);
        alice.get("/api/orders/search",filter).then().statusCode(200).body("id",hasItem(r.id().toString()))
            .body("owner",everyItem(equalTo("alice"))).body("state.status",everyItem(equalTo("FULFILLING")));
        bob.get("/api/orders/search",filter).then().statusCode(200).body("id",not(hasItem(r.id().toString())));
    }
    @Test(groups="functional") public void F29_orderSummaryTracksNewOrder(){
        long before=groupCount(alice.get("/api/orders/summary").jsonPath().getList("$"),"status","FULFILLING");
        var r=ready();assertEquals(groupCount(alice.get("/api/orders/summary").jsonPath().getList("$"),"status","FULFILLING"),before+1);
        scenario.cancelAndWait(r);assertEquals(groupCount(alice.get("/api/orders/summary").jsonPath().getList("$"),"status","FULFILLING"),before);
    }
    @Test(groups="functional") public void F30_catalogPagesHaveStableOrdering(){
        var first=alice.get("/api/inventory/catalog",Map.of("limit",1,"offset",0));
        var second=alice.get("/api/inventory/catalog",Map.of("limit",1,"offset",1));
        first.then().statusCode(200);second.then().statusCode(200);
        assertEquals(first.jsonPath().getList("sku"),List.of("SKU-1"));
        assertEquals(second.jsonPath().getList("sku"),List.of("SKU-EMPTY"));
    }
    @Test(groups="functional") public void F31_availabilityFilterOmitsInsufficientStock(){
        var r=alice.get("/api/inventory/available",Map.of("minimum",1));
        r.then().statusCode(200).body("sku",not(hasItem("SKU-EMPTY")));
        assertTrue(r.jsonPath().getList("available",Long.class).stream().allMatch(n->n>=1));
    }
    @Test(groups="data") public void D16_inventorySummaryReconcilesAuthoritativeRows(){
        var detail=alice.get("/api/inventory").jsonPath().getList("$",Map.class);
        var summary=alice.get("/api/inventory/summary");summary.then().statusCode(200);
        assertEquals(summary.jsonPath().getInt("sku_count"),detail.size());
        for(String field:List.of("available","reserved","sold"))
            assertEquals(summary.jsonPath().getLong(field),detail.stream().mapToLong(row->((Number)row.get(field)).longValue()).sum());
    }
    @Test(groups="functional") public void F32_reservationSearchFollowsCompensation(){
        var r=ready();var query=Map.of("sku",r.input().sku(),"status","HELD","limit",100);
        ops.get("/api/inventory/reservations",query).then().statusCode(200).body("orderId",hasItem(r.id().toString()));
        scenario.cancelAndWait(r);
        ops.get("/api/inventory/reservations",query).then().statusCode(200).body("orderId",not(hasItem(r.id().toString())));
    }
    @Test(groups="functional") public void F33_paymentListFiltersLedgerStatus(){
        var r=ready();ops.get("/api/payments",Map.of("status","CAPTURED","limit",100)).then().statusCode(200)
            .body("status",everyItem(equalTo("CAPTURED"))).body("orderId",hasItem(r.id().toString()));
    }
    @Test(groups="data") public void D17_paymentSummaryReflectsCaptureAndRefund(){
        List<Map<String,Object>> before=ops.get("/api/payments/summary").jsonPath().getList("$");
        long count=groupCount(before,"status","CAPTURED"),captured=groupValue(before,"status","CAPTURED","captured");
        var r=ready();List<Map<String,Object>> after=ops.get("/api/payments/summary").jsonPath().getList("$");
        assertEquals(groupCount(after,"status","CAPTURED"),count+1);assertEquals(groupValue(after,"status","CAPTURED","captured"),captured+r.input().amount());
        scenario.cancelAndWait(r);List<Map<String,Object>> cancelled=ops.get("/api/payments/summary").jsonPath().getList("$");
        assertEquals(groupCount(cancelled,"status","CAPTURED"),count);
    }
    @Test(groups="data") public void D18_refundableBalanceMatchesLedger(){
        var r=ready();var path="/api/payments/"+r.id()+"/balance";
        var before=ops.get(path);before.then().statusCode(200);
        assertEquals(before.jsonPath().getLong("netCaptured"),r.input().amount());assertEquals(before.jsonPath().getLong("refundable"),r.input().amount());
        scenario.cancelAndWait(r);ops.get(path).then().statusCode(200).body("netCaptured",equalTo(0)).body("refundable",equalTo(0)).body("status",equalTo("REFUNDED"));
    }
    @Test(groups="functional") public void F34_deliveryQueueRemovesShippedOrder(){
        var r=ready();var query=Map.of("status","READY","limit",100);
        ops.get("/api/deliveries",query).then().statusCode(200).body("orderId",hasItem(r.id().toString()));
        ops.post("/api/deliveries/"+r.id()+"/ship").then().statusCode(200);scenario.waitFor(r,"SHIPPED");
        ops.get("/api/deliveries",query).then().statusCode(200).body("orderId",not(hasItem(r.id().toString())));
    }
    @Test(groups="data") public void D19_deliverySummaryTracksReadyWork(){
        long before=groupCount(ops.get("/api/deliveries/summary").jsonPath().getList("$"),"status","READY");
        var r=ready();assertEquals(groupCount(ops.get("/api/deliveries/summary").jsonPath().getList("$"),"status","READY"),before+1);
        scenario.cancelAndWait(r);assertEquals(groupCount(ops.get("/api/deliveries/summary").jsonPath().getList("$"),"status","READY"),before);
    }
    @Test(groups="functional") public void F35_notificationSearchFiltersEventType(){
        var r=ready();var query=Map.of("type","ORDER_STATUS_FULFILLING","limit",100);
        await().atMost(Duration.ofSeconds(30)).until(()->ops.get("/api/notifications",query).jsonPath().getList("order_id",String.class).contains(r.id().toString()));
        ops.get("/api/notifications",query).then().statusCode(200).body("event_type",everyItem(equalTo("ORDER_STATUS_FULFILLING")));
    }
    @Test(groups="data") public void D20_notificationSummaryCountsConfirmedEvent(){
        var r=ready();await().atMost(Duration.ofSeconds(30)).until(()->ops.get("/api/notifications/"+r.id()).jsonPath().getList("event_type").contains("ORDER_STATUS_FULFILLING"));
        long before=groupCount(ops.get("/api/notifications/summary").jsonPath().getList("$"),"event_type","ORDER_STATUS_CANCELLED");
        scenario.cancelAndWait(r);await().atMost(Duration.ofSeconds(30)).until(()->groupCount(ops.get("/api/notifications/summary").jsonPath().getList("$"),"event_type","ORDER_STATUS_CANCELLED")>=before+1);
    }
    @Test(groups="functional") public void F36_queryParametersAreValidated(){
        alice.get("/api/orders/search",Map.of("status","UNKNOWN")).then().statusCode(400);
        alice.get("/api/orders/search",Map.of("status","FULFILLING","limit",101)).then().statusCode(400);
        alice.get("/api/inventory/available",Map.of("minimum",0)).then().statusCode(400);
        ops.get("/api/notifications",Map.of("type","UNKNOWN")).then().statusCode(400);
    }
    @Test(groups="auth") public void A11_customerCannotReadOperationalAggregates(){
        alice.get("/api/payments/summary").then().statusCode(403);alice.get("/api/deliveries/summary").then().statusCode(403);
        alice.get("/api/notifications/summary").then().statusCode(403);
        alice.get("/api/inventory/reservations",Map.of("sku","SKU-1","status","HELD")).then().statusCode(403);
    }
    private static long groupCount(List<Map<String,Object>> rows,String field,String value){return groupValue(rows,field,value,"count");}
    private static long groupValue(List<Map<String,Object>> rows,String field,String value,String measure){
        return rows.stream().filter(r->value.equals(r.get(field))).mapToLong(r->((Number)r.get(measure)).longValue()).sum();
    }
}
