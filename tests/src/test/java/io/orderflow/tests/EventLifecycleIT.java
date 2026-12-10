package io.orderflow.tests;

import io.orderflow.automation.ScenarioOrchestrator.OrderRef;
import io.orderflow.automation.KafkaEventValidator.Observed;
import org.testng.annotations.Test;
import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;
import static org.testng.Assert.*;
import static org.awaitility.Awaitility.await;

/** Causal assertions apply only to events in the same aggregate's broker partition. */
public class EventLifecycleIT extends LabTest {
    private List<Observed> events(OrderRef r,String... types){
        return kafka.await(r.id(),r.correlation(),Set.of(types),Duration.ofSeconds(30));
    }
    private Set<UUID> ids(List<Observed> records,String type){
        return records.stream().filter(x->x.message().type().equals(type)).map(x->x.message().id()).collect(Collectors.toSet());
    }
    private List<String> notifications(OrderRef r){
        return ops.get("/api/notifications/"+r.id()).jsonPath().getList("event_type",String.class);
    }
    @Test(groups="async") public void K06_reservationPendingPrecedesPaymentPending(){
        var r=ready();var e=events(r,"ORDER_STATUS_RESERVATION_PENDING","ORDER_STATUS_PAYMENT_PENDING");
        kafka.assertBefore(e,"ORDER_STATUS_RESERVATION_PENDING","ORDER_STATUS_PAYMENT_PENDING");
    }
    @Test(groups="async") public void K07_orderPaidPrecedesFulfillmentProjection(){
        var r=ready();var e=events(r,"ORDER_STATUS_PAID","ORDER_STATUS_FULFILLING");
        kafka.assertBefore(e,"ORDER_STATUS_PAID","ORDER_STATUS_FULFILLING");
    }
    @Test(groups="async") public void K08_shipmentTriggersInventoryCommit(){
        var r=ready();scenario.shipAndDeliver(r);var e=events(r,"DELIVERY_SHIPPED","RESERVATION_COMMITTED");
        kafka.assertBefore(e,"DELIVERY_SHIPPED","RESERVATION_COMMITTED");
    }
    @Test(groups="async") public void K09_shippedStatusPrecedesDeliveredStatus(){
        var r=ready();scenario.shipAndDeliver(r);var e=events(r,"ORDER_STATUS_SHIPPED","ORDER_STATUS_DELIVERED");
        kafka.assertBefore(e,"ORDER_STATUS_SHIPPED","ORDER_STATUS_DELIVERED");
    }
    @Test(groups="async") public void K10_notificationReferencesRealFulfillmentEvent(){
        var r=ready();var e=events(r,"ORDER_STATUS_FULFILLING");
        await().atMost(Duration.ofSeconds(30)).until(()->notifications(r).contains("ORDER_STATUS_FULFILLING"));
        var response=ops.get("/api/notifications/"+r.id());response.then().statusCode(200);
        List<Map<String,Object>> rows=response.jsonPath().getList("$");
        var actual=rows.stream().filter(x->"ORDER_STATUS_FULFILLING".equals(x.get("event_type"))).map(x->UUID.fromString(x.get("event_id").toString())).collect(Collectors.toSet());
        assertEquals(actual,ids(e,"ORDER_STATUS_FULFILLING"));
    }
    @Test(groups="async") public void K11_rejectedReservationPrecedesFailure(){
        var r=create("SKU-EMPTY",1,100);scenario.waitFor(r,"FAILED");var e=events(r,"RESERVATION_REJECTED","ORDER_STATUS_FAILED");
        kafka.assertBefore(e,"RESERVATION_REJECTED","ORDER_STATUS_FAILED");assertTrue(ids(e,"PAYMENT_CAPTURED").isEmpty());
        assertTrue(database.payment(r.id()).isEmpty());
    }
    @Test(groups="async") public void K12_replayUsesOriginalLogicalCreationEvent(){
        var input=data.ordinary();var r=create(input);scenario.waitFor(r,"FULFILLING");var before=events(r,"ORDER_STATUS_RESERVATION_PENDING","DELIVERY_READY");
        alice.post("/api/orders",input.body(),input.key(),input.correlation()).then().statusCode(200);
        scenario.cancelAndWait(r);var after=events(r,"ORDER_STATUS_RESERVATION_PENDING","ORDER_STATUS_CANCELLED");
        assertEquals(ids(after,"ORDER_STATUS_RESERVATION_PENDING"),ids(before,"ORDER_STATUS_RESERVATION_PENDING"));assertEquals(ids(after,"ORDER_STATUS_RESERVATION_PENDING").size(),1);
    }
    @Test(groups="async") public void K13_envelopeCarriesExactBusinessPayload(){
        var r=create("SKU-1",3,123);scenario.waitFor(r,"FULFILLING");
        for(var e:events(r,"RESERVED","PAYMENT_CAPTURED","DELIVERY_READY")){
            assertEquals(e.message().sku(),r.input().sku());assertEquals(e.message().quantity(),r.input().quantity());
            assertEquals(e.message().amount(),r.input().amount());assertEquals(e.message().schemaVersion(),1);
        }
    }
    @Test(groups="async") public void K14_transportDuplicatesShareLogicalIdentity(){
        var r=ready();scenario.cancelAndWait(r);var e=events(r,"PAYMENT_CAPTURED","PAYMENT_REFUNDED","RESERVATION_RELEASED","ORDER_STATUS_CANCELLED");
        for(String type:List.of("PAYMENT_CAPTURED","PAYMENT_REFUNDED","RESERVATION_RELEASED","ORDER_STATUS_CANCELLED"))assertEquals(ids(e,type).size(),1,type);
        assertEquals(e.stream().map(Observed::message).collect(Collectors.groupingBy(m->m.id())).values().stream().filter(ms->ms.stream().map(m->m.type()).distinct().count()>1).count(),0L);
    }
    @Test(groups="async") public void K15_interleavedOrdersHaveSeparateEventStreams(){
        var a=create("SKU-1",1,111);var b=create("SKU-1",1,112);scenario.waitFor(a,"FULFILLING");scenario.waitFor(b,"FULFILLING");
        var ea=events(a,"PAYMENT_CAPTURED");var eb=events(b,"PAYMENT_CAPTURED");
        assertTrue(Collections.disjoint(ids(ea,"PAYMENT_CAPTURED"),ids(eb,"PAYMENT_CAPTURED")));
        assertTrue(ea.stream().allMatch(x->x.message().amount()==111));assertTrue(eb.stream().allMatch(x->x.message().amount()==112));
    }
    @Test(groups="async") public void K16_cancelRetainsOriginalCorrelation(){
        var r=ready();scenario.cancelAndWait(r);var e=events(r,"DELIVERY_CANCELLED","PAYMENT_REFUNDED","ORDER_STATUS_CANCELLED");
        assertTrue(e.stream().allMatch(x->r.correlation().equals(x.message().correlationId())));
    }
    @Test(groups="async") public void K17_notificationsContainConfirmedDeliveryMilestones(){
        var r=ready();scenario.shipAndDeliver(r);var expected=Set.of("ORDER_STATUS_PAID","ORDER_STATUS_FULFILLING","ORDER_STATUS_SHIPPED","ORDER_STATUS_DELIVERED");
        await().atMost(Duration.ofSeconds(30)).until(()->notifications(r).containsAll(expected));
        var n=notifications(r);for(String type:expected)assertEquals(Collections.frequency(n,type),1,type);
    }
    @Test(groups="async") public void K18_rejectionEnvelopePreservesRequestedSku(){
        var r=create("SKU-EMPTY",2,109);scenario.waitFor(r,"FAILED");var e=events(r,"RESERVATION_REJECTED");
        var rejection=e.stream().filter(x->"RESERVATION_REJECTED".equals(x.message().type())).findFirst().orElseThrow().message();
        assertEquals(rejection.sku(),"SKU-EMPTY");assertEquals(rejection.quantity(),2);assertEquals(rejection.amount(),218L);
    }
    @Test(groups="async") public void K19_reconciliationPublishesSingleLogicalConfirmation(){
        var r=create("SKU-1",1,17);scenario.waitFor(r,"FULFILLING");var e=events(r,"PAYMENT_UNCERTAIN","PAYMENT_CAPTURED","DELIVERY_READY");
        assertEquals(ids(e,"PAYMENT_UNCERTAIN").size(),1);assertEquals(ids(e,"PAYMENT_CAPTURED").size(),1);
        assertEquals(ops.get("/api/payments/"+r.id()+"/history").jsonPath().getList("operation",String.class),List.of("CAPTURE","RECONCILE"));
    }
    @Test(groups="async") public void K20_refundEventPrecedesConfirmedCancellation(){
        var r=ready();scenario.cancelAndWait(r);var e=events(r,"PAYMENT_REFUNDED","ORDER_STATUS_CANCELLED");
        kafka.assertBefore(e,"PAYMENT_REFUNDED","ORDER_STATUS_CANCELLED");
        assertTrue(e.stream().filter(x->"PAYMENT_REFUNDED".equals(x.message().type())).allMatch(x->x.message().amount()==r.input().amount()));
    }
}
