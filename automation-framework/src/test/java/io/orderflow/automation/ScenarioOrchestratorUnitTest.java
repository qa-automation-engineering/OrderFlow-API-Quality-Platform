package io.orderflow.automation;

import io.restassured.builder.ResponseBuilder;
import io.restassured.response.Response;
import org.awaitility.core.ConditionTimeoutException;
import org.testng.annotations.*;
import java.time.Duration;
import java.util.UUID;
import static org.mockito.Mockito.*;
import static org.testng.Assert.*;

public class ScenarioOrchestratorUnitTest {
    private ApiClient customer,ops;
    private ScenarioOrchestrator scenario;
    private TestDataFactory.OrderInput input;
    private ScenarioOrchestrator.OrderRef ref;
    @BeforeMethod public void setup(){
        customer=mock(ApiClient.class);ops=mock(ApiClient.class);
        scenario=new ScenarioOrchestrator(customer,ops,Duration.ofSeconds(5),Duration.ofMillis(20));
        input=new TestDataFactory(3).order("SKU-1",2,123);
        ref=new ScenarioOrchestrator.OrderRef(UUID.randomUUID(),input.correlation(),input);
    }
    private static Response response(int status,String body){return new ResponseBuilder().setStatusCode(status).setContentType("application/json").setBody(body).build();}
    private Response state(String state){return response(200,"{\"state\":{\"status\":\""+state+"\"}}");}
    private String path(){return "/api/orders/"+ref.id();}
    private String creation(UUID correlation){return "{\"id\":\""+ref.id()+"\",\"correlationId\":\""+correlation+"\"}";}
    private void creationResponse(int code,UUID correlation){when(customer.post("/api/orders",input.body(),input.key(),input.correlation())).thenReturn(response(code,creation(correlation)));}
    @Test public void createChecksIdentityAndCorrelation(){creationResponse(201,input.correlation());assertEquals(scenario.create(input),ref);}
    @Test public void createRejectsMismatchedCorrelation(){creationResponse(201,UUID.randomUUID());expectThrows(AssertionError.class,()->scenario.create(input));}
    @Test public void createRejectsUnexpectedResponse(){creationResponse(200,input.correlation());expectThrows(AssertionError.class,()->scenario.create(input));}
    @Test public void pollingWaitsForAuthoritativeState(){
        when(customer.get(path())).thenReturn(response(503,"{}"),state("PAYMENT_PENDING"),state("FULFILLING"));
        assertEquals(scenario.waitFor(ref,"FULFILLING").jsonPath().getString("state.status"),"FULFILLING");
        verify(customer,times(3)).get(path());
    }
    @Test public void pollingDoesNotAcceptNonSuccessfulResponse(){
        when(customer.get(path())).thenReturn(response(500,"{\"state\":{\"status\":\"FULFILLING\"}}"));
        var bounded=new ScenarioOrchestrator(customer,ops,Duration.ofMillis(300),Duration.ofMillis(20)); expectThrows(ConditionTimeoutException.class,()->bounded.waitFor(ref,"FULFILLING"));
    }
    @Test public void cancellationWaitsForTerminalState(){
        when(customer.post(path()+"/cancel")).thenReturn(response(202,"{}"));when(customer.get(path())).thenReturn(state("CANCELLATION_PENDING"),state("CANCELLED"));
        scenario.cancelAndWait(ref);verify(customer).post(path()+"/cancel");verify(customer,times(2)).get(path());
    }
    @Test public void shippingThenDeliveryWaitsInOrder(){
        when(customer.get(path())).thenReturn(state("FULFILLING"),state("SHIPPED"),state("DELIVERED"));
        when(ops.post("/api/deliveries/"+ref.id()+"/ship")).thenReturn(response(200,"{}"));
        when(ops.post("/api/deliveries/"+ref.id()+"/deliver")).thenReturn(response(200,"{}"));
        scenario.shipAndDeliver(ref);
        var order=inOrder(customer,ops);order.verify(customer).get(path());order.verify(ops).post("/api/deliveries/"+ref.id()+"/ship");order.verify(customer).get(path());order.verify(ops).post("/api/deliveries/"+ref.id()+"/deliver");order.verify(customer).get(path());
    }
    @Test public void compensationChecksFinancialEquality(){
        when(ops.get("/api/inventory/reservations/"+ref.id())).thenReturn(response(200,"{\"status\":\"RELEASED\"}"));
        when(ops.get("/api/payments/"+ref.id())).thenReturn(response(200,"{\"captured\":246,\"refunded\":246}"),response(200,"{\"captured\":246,\"refunded\":245}"));
        scenario.assertCompensated(ref);expectThrows(AssertionError.class,()->scenario.assertCompensated(ref));
    }
}
