package io.orderflow.tests;
import org.testng.annotations.*;
import java.util.*;
import static org.testng.Assert.*;
import static org.hamcrest.Matchers.*;
public class FunctionalIT extends LabTest {
    @Test(groups={"smoke","functional"}) public void F01_createAndRead(){var ref=ready();alice.get("/api/orders/"+ref.id()).then().statusCode(200).body("owner",equalTo("alice")).body("state.status",equalTo("FULFILLING"));}
    @Test(groups="functional") public void F02_identicalRequestIsIdempotent(){var input=data.ordinary();var ref=create(input);alice.post("/api/orders",input.body(),input.key(),input.correlation()).then().statusCode(200).body("id",equalTo(ref.id().toString()));}
    @Test(groups="functional") public void F03_changedPayloadConflicts(){var input=data.ordinary();create(input);alice.post("/api/orders",Map.of("sku",input.sku(),"quantity",input.quantity()+1,"unitPrice",input.unitPrice()),input.key(),input.correlation()).then().statusCode(409);}
    @DataProvider(name="invalidPayloads") public Object[][] invalid(){return new Object[][]{
        {"missing-sku",Map.of("quantity",1,"unitPrice",100)}, {"missing-quantity",Map.of("sku","SKU-1","unitPrice",100)}, {"missing-price",Map.of("sku","SKU-1","quantity",1)},
        {"empty-sku",Map.of("sku","","quantity",1,"unitPrice",100)},{"invalid-sku",Map.of("sku","space value","quantity",1,"unitPrice",100)},{"long-sku",Map.of("sku","x".repeat(65),"quantity",1,"unitPrice",100)},
        {"zero-quantity",Map.of("sku","SKU-1","quantity",0,"unitPrice",100)},{"negative-quantity",Map.of("sku","SKU-1","quantity",-1,"unitPrice",100)},{"excess-quantity",Map.of("sku","SKU-1","quantity",1001,"unitPrice",100)},
        {"zero-price",Map.of("sku","SKU-1","quantity",1,"unitPrice",0)},{"negative-price",Map.of("sku","SKU-1","quantity",1,"unitPrice",-1)},{"excess-price",Map.of("sku","SKU-1","quantity",1,"unitPrice",100000001)},
        {"non-numeric-quantity",Map.of("sku","SKU-1","quantity","not-number","unitPrice",100)},{"non-numeric-price",Map.of("sku","SKU-1","quantity",1,"unitPrice","not-number")},
        {"malformed-json","{bad-json"},{"array-instead-of-object",List.of("SKU-1",1,100)}
    };}
    @Test(dataProvider="invalidPayloads",groups="functional") public void F04_invalidPayload(String label,Object payload){alice.post("/api/orders",payload,data.key(),UUID.randomUUID()).then().statusCode(400);}
    @DataProvider(name="keys") public Object[][] keys(){return new Object[][]{{null},{""},{"with space"},{"x".repeat(65)},{"?"}};}
    @Test(dataProvider="keys",groups="functional") public void F05_invalidIdempotencyKey(String key){alice.post("/api/orders",data.ordinary().body(),key,UUID.randomUUID()).then().statusCode(400);}
    @DataProvider(name="pagination") public Object[][] pages(){return new Object[][]{{0,0},{101,0},{10,-1},{-1,0}};}
    @Test(dataProvider="pagination",groups="functional") public void F06_invalidPagination(int limit,int offset){alice.get("/api/orders",Map.of("limit",limit,"offset",offset)).then().statusCode(400);}
    @Test(groups="functional") public void F07_paginationLimit(){ready();ready();alice.get("/api/orders",Map.of("limit",1,"offset",0)).then().statusCode(200).body("size()",equalTo(1));}
    @Test(groups="functional") public void F08_paginationBeyondEnd(){alice.get("/api/orders",Map.of("limit",10,"offset",1000000)).then().statusCode(200).body("size()",equalTo(0));}
    @Test(groups="functional") public void F09_unknownOrder(){alice.get("/api/orders/"+UUID.randomUUID()).then().statusCode(404);}
    @Test(groups="functional") public void F10_unknownSku(){alice.get("/api/inventory/stock/UNKNOWN-SKU").then().statusCode(404);}
    @Test(groups="functional") public void F11_unknownCatalog(){alice.get("/api/inventory/catalog/UNKNOWN-SKU").then().statusCode(404);}
    @Test(groups="functional") public void F12_stockList(){alice.get("/api/inventory").then().statusCode(200).body("sku",hasItems("SKU-1","SKU-LOW","SKU-EMPTY"));}
    @Test(groups="functional") public void F13_catalogName(){alice.get("/api/inventory/catalog/SKU-1").then().statusCode(200).body("name",equalTo("Standard item"));}
    @Test(groups="functional") public void F14_unknownReservation(){ops.get("/api/inventory/reservations/"+UUID.randomUUID()).then().statusCode(404);}
    @Test(groups="functional") public void F15_unknownPayment(){ops.get("/api/payments/"+UUID.randomUUID()).then().statusCode(404);}
    @Test(groups="functional") public void F16_unknownDelivery(){ops.get("/api/deliveries/"+UUID.randomUUID()).then().statusCode(404);}
    @Test(groups="functional") public void F17_unknownOrderCancellation(){alice.post("/api/orders/"+UUID.randomUUID()+"/cancel").then().statusCode(404);}
    @Test(groups="functional") public void F18_unknownOrderHistory(){alice.get("/api/orders/"+UUID.randomUUID()+"/history").then().statusCode(404);}
    @Test(groups="functional") public void F19_invalidOrderIdentifier(){alice.get("/api/orders/not-a-uuid").then().statusCode(400);}
    @Test(groups="functional") public void F20_minimumAmount(){var r=create("SKU-1",1,1);scenario.waitFor(r,"FULFILLING");ops.get("/api/payments/"+r.id()).then().statusCode(200).body("captured",equalTo(1));}
    @Test(groups="functional") public void F21_maxUnitPrice(){var r=create("SKU-1",1,100000000);scenario.waitFor(r,"FULFILLING");assertEquals(ops.get("/api/payments/"+r.id()).jsonPath().getLong("captured"),100000000L);}
    @Test(groups="functional") public void F22_repeatedCancel(){var r=ready();scenario.cancelAndWait(r);alice.post("/api/orders/"+r.id()+"/cancel").then().statusCode(202).body("state.status",equalTo("CANCELLED"));}
    @Test(groups="functional") public void F23_cancelAfterShipmentConflict(){var r=ready();ops.post("/api/deliveries/"+r.id()+"/ship").then().statusCode(200);scenario.waitFor(r,"SHIPPED");alice.post("/api/orders/"+r.id()+"/cancel").then().statusCode(409);}
    @Test(groups="functional") public void F24_deliverBeforeShipmentConflict(){var r=ready();ops.post("/api/deliveries/"+r.id()+"/deliver").then().statusCode(409);}
    @Test(groups="functional") public void F25_shipAfterCancellationConflict(){var r=ready();scenario.cancelAndWait(r);ops.post("/api/deliveries/"+r.id()+"/ship").then().statusCode(409);}
    @Test(groups="functional") public void F26_unknownNotificationsEmpty(){ops.get("/api/notifications/"+UUID.randomUUID()).then().statusCode(200).body("size()",equalTo(0));}
}
