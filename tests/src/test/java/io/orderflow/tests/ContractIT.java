package io.orderflow.tests;
import org.testng.annotations.Test;
import org.testng.annotations.DataProvider;
import static io.restassured.module.jsv.JsonSchemaValidator.matchesJsonSchemaInClasspath;
import static org.hamcrest.Matchers.*;
import java.util.UUID;
import java.time.Duration;
import static org.awaitility.Awaitility.await;
public class ContractIT extends LabTest {
    private void schema(io.restassured.response.Response r,String name){r.then().statusCode(200).contentType(containsString("json")).body(matchesJsonSchemaInClasspath("schemas/"+name+".json"));}
    @Test(groups="contract") public void C01_orderSchema(){var r=ready();schema(alice.get("/api/orders/"+r.id()),"Order");}
    @Test(groups="contract") public void C02_orderListSchema(){ready();schema(alice.get("/api/orders"),"OrderList");}
    @Test(groups="contract") public void C03_stockSchema(){schema(alice.get("/api/inventory/stock/SKU-1"),"Stock");}
    @Test(groups="contract") public void C04_stockListSchema(){schema(alice.get("/api/inventory"),"StockList");}
    @Test(groups="contract") public void C05_catalogSchema(){schema(alice.get("/api/inventory/catalog/SKU-1"),"Catalog");}
    @Test(groups="contract") public void C06_reservationSchema(){var r=ready();schema(ops.get("/api/inventory/reservations/"+r.id()),"Reservation");}
    @Test(groups="contract") public void C07_paymentSchema(){var r=ready();schema(ops.get("/api/payments/"+r.id()),"Payment");}
    @Test(groups="contract") public void C08_deliverySchema(){var r=ready();schema(ops.get("/api/deliveries/"+r.id()),"Delivery");}
    @Test(groups="contract") public void C09_grpcProjectionSchema(){schema(alice.get("/api/orders/availability/SKU-1"),"Stock");}
    @Test(groups="contract") public void C10_notificationsSchema(){var r=ready();await().atMost(Duration.ofSeconds(30)).until(()->ops.get("/api/notifications/"+r.id()).jsonPath().getList("event_type").contains("ORDER_STATUS_FULFILLING"));schema(ops.get("/api/notifications/"+r.id()),"NotificationList");}
    @Test(groups="contract") public void C11_problemDetails(){alice.get("/api/orders/"+UUID.randomUUID()).then().statusCode(404).contentType(containsString("problem+json")).body("status",equalTo(404)).body("detail",notNullValue());}
    @Test(groups="contract") public void C12_correlationHeaderMatchesCreation(){var input=data.ordinary();var response=alice.post("/api/orders",input.body(),input.key(),input.correlation());response.then().statusCode(201).header("X-Correlation-ID",input.correlation().toString()).body(matchesJsonSchemaInClasspath("schemas/Order.json"));track(new io.orderflow.automation.ScenarioOrchestrator.OrderRef(UUID.fromString(response.jsonPath().getString("id")),input.correlation(),input));}
}
