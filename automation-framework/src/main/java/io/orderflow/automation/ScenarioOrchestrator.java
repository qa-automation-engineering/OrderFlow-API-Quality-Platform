package io.orderflow.automation;

import io.restassured.response.Response;
import java.time.Duration;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import static org.awaitility.Awaitility.await;

/** Assertion polling, not fixed sleeps; no transport errors are treated as success. */
public final class ScenarioOrchestrator {
    private final ApiClient customer,ops;
    private final Duration limit,poll;
    public ScenarioOrchestrator(ApiClient customer,ApiClient ops){
        this(customer,ops,Duration.ofSeconds(60),Duration.ofMillis(350));
    }
    ScenarioOrchestrator(ApiClient customer,ApiClient ops,Duration limit,Duration poll){
        this.customer=customer;this.ops=ops;this.limit=limit;this.poll=poll;
    }
    public record OrderRef(UUID id,UUID correlation,TestDataFactory.OrderInput input){}
    public OrderRef create(TestDataFactory.OrderInput input){
        Response r=customer.post("/api/orders",input.body(),input.key(),input.correlation());r.then().statusCode(201);
        UUID id=UUID.fromString(r.jsonPath().getString("id"));
        if(!input.correlation().toString().equals(r.jsonPath().getString("correlationId")))throw new AssertionError("Correlation was not propagated");
        return new OrderRef(id,input.correlation(),input);
    }
    public Response waitFor(OrderRef ref,String... statuses){
        var expected=Set.of(statuses);var response=new AtomicReference<Response>();
        await().alias("order "+ref.id+" reaches "+expected).pollInterval(poll).atMost(limit).until(()->{
            var r=customer.get("/api/orders/"+ref.id);response.set(r);
            if(r.statusCode()!=200)return false;
            return expected.contains(r.jsonPath().getString("state.status"));
        });
        return response.get();
    }
    public void cancelAndWait(OrderRef ref){customer.post("/api/orders/"+ref.id+"/cancel").then().statusCode(202);waitFor(ref,"CANCELLED");}
    public void shipAndDeliver(OrderRef ref){waitFor(ref,"FULFILLING");ops.post("/api/deliveries/"+ref.id+"/ship").then().statusCode(200);waitFor(ref,"SHIPPED");ops.post("/api/deliveries/"+ref.id+"/deliver").then().statusCode(200);waitFor(ref,"DELIVERED");}
    public void assertCompensated(OrderRef ref){
        ops.get("/api/inventory/reservations/"+ref.id).then().statusCode(200).body("status",org.hamcrest.Matchers.equalTo("RELEASED"));
        var p=ops.get("/api/payments/"+ref.id);p.then().statusCode(200);
        if(p.jsonPath().getLong("captured")!=p.jsonPath().getLong("refunded"))throw new AssertionError("Net capture remains after compensation");
    }
}
