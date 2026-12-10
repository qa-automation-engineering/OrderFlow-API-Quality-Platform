package io.orderflow.tests;

import org.testng.annotations.Test;
import io.restassured.response.Response;
import java.util.*;
import static io.restassured.module.jsv.JsonSchemaValidator.matchesJsonSchemaInClasspath;
import static org.hamcrest.Matchers.*;
import static org.testng.Assert.*;

public class ExtendedContractIT extends LabTest {
    private void schema(Response response,int status,String contract){
        response.then().statusCode(status).body(matchesJsonSchemaInClasspath("schemas/"+contract+".json"));
    }
    private void problem(Response response,int status){
        response.then().contentType(containsString("problem+json")).body("status",equalTo(status));schema(response,status,"Problem");
    }
    @Test(groups="contract") public void C13_orderHistoryContract(){
        var r=ready();schema(alice.get("/api/orders/"+r.id()+"/history"),200,"OrderHistory");
    }
    @Test(groups="contract") public void C14_paymentHistoryContract(){
        var r=ready();schema(ops.get("/api/payments/"+r.id()+"/history"),200,"PaymentHistory");
    }
    @Test(groups="contract") public void C15_deliveryHistoryContract(){
        var r=ready();schema(ops.get("/api/deliveries/"+r.id()+"/history"),200,"DeliveryHistory");
    }
    @Test(groups="contract") public void C16_acceptedCancellationReturnsOrderProjection(){
        var r=ready();schema(alice.post("/api/orders/"+r.id()+"/cancel"),202,"Order");scenario.waitFor(r,"CANCELLED");
    }
    @Test(groups="contract") public void C17_shipResponseUsesDeliveryContract(){
        var r=ready();schema(ops.post("/api/deliveries/"+r.id()+"/ship"),200,"Delivery");scenario.waitFor(r,"SHIPPED");
    }
    @Test(groups="contract") public void C18_deliverResponseUsesDeliveryContract(){
        var r=ready();ops.post("/api/deliveries/"+r.id()+"/ship").then().statusCode(200);scenario.waitFor(r,"SHIPPED");
        schema(ops.post("/api/deliveries/"+r.id()+"/deliver"),200,"Delivery");scenario.waitFor(r,"DELIVERED");
    }
    @Test(groups="contract") public void C19_idempotentReplayUsesSameResponseContract(){
        var input=data.ordinary();var r=create(input);
        schema(alice.post("/api/orders",input.body(),input.key(),input.correlation()),200,"Order");
        scenario.waitFor(r,"FULFILLING");
    }
    @Test(groups="contract") public void C20_validationProblemHasStableShape(){
        problem(alice.post("/api/orders",Map.of("sku","SKU-1","quantity",0,"unitPrice",100),data.key(),UUID.randomUUID()),400);
    }
    @Test(groups="contract") public void C21_stateConflictProblemHasStableShape(){
        var r=ready();problem(ops.post("/api/deliveries/"+r.id()+"/deliver"),409);
    }
    @Test(groups="contract") public void C22_missingPaymentProblemHasStableShape(){
        problem(ops.get("/api/payments/"+UUID.randomUUID()),404);
    }
    @Test(groups="contract") public void C23_readResponseContainsUuidCorrelationHeader(){
        var r=alice.get("/api/inventory/catalog/SKU-1");r.then().statusCode(200);
        String header=r.getHeader("X-Correlation-ID");assertNotNull(header);assertEquals(UUID.fromString(header).toString(),header);
    }
    @Test(groups="contract") public void C24_unauthenticatedResponseAdvertisesBasicChallenge(){
        anonymous.get("/api/orders").then().statusCode(401).header("WWW-Authenticate",startsWith("Basic"));
    }
    @Test(groups="contract") public void C25_healthContract(){
        anonymous.get("/health").then().statusCode(200).contentType(containsString("json")).body("status",equalTo("UP"));
    }
}
