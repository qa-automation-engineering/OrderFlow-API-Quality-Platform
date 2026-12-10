package io.orderflow.tests;
import io.orderflow.automation.*;
import io.orderflow.automation.ScenarioOrchestrator.OrderRef;
import org.testng.annotations.*;
import org.testng.ITestResult;
import java.time.Duration;
import java.util.*;
import static org.awaitility.Awaitility.await;
import static org.testng.Assert.*;

public abstract class LabTest {
    protected Environment env;protected ApiClient alice,bob,ops,anonymous;
    protected TestDataFactory data;protected ScenarioOrchestrator scenario;
    protected DatabaseConsistencyEngine database;protected KafkaEventValidator kafka;
    private final List<OrderRef> orders=Collections.synchronizedList(new ArrayList<>());
    @BeforeClass(alwaysRun=true) public void configure(){
        env=Environment.load();alice=new ApiClient(env,ApiClient.Identity.ALICE);
        bob=new ApiClient(env,ApiClient.Identity.BOB);ops=new ApiClient(env,ApiClient.Identity.OPS);
        anonymous=new ApiClient(env,ApiClient.Identity.ANONYMOUS);data=new TestDataFactory(20261210L);
        scenario=new ScenarioOrchestrator(alice,ops);database=new DatabaseConsistencyEngine(env);kafka=new KafkaEventValidator();
        await().atMost(Duration.ofSeconds(40)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions().until(()->anonymous.get("/health").statusCode()==200);
    }
    protected OrderRef create(String sku,int quantity,long price){return create(data.order(sku,quantity,price));}
    protected OrderRef create(TestDataFactory.OrderInput input){var order=scenario.create(input);track(order);return order;}
    protected void track(OrderRef ref){synchronized(orders){if(orders.stream().noneMatch(r->r.id().equals(ref.id())))orders.add(ref);}}
    protected OrderRef ready(){var ref=create(data.ordinary());scenario.waitFor(ref,"FULFILLING");return ref;}
    private String terminal(OrderRef ref){
        var r=alice.get("/api/orders/"+ref.id());r.then().statusCode(200);
        String status=r.jsonPath().getString("state.status");
        if(Set.of("DELIVERED","SHIPPED","FAILED","CANCELLED").contains(status))return status;
        if(!status.equals("CANCELLATION_PENDING")){
            var cancel=alice.post("/api/orders/"+ref.id()+"/cancel");
            if(cancel.statusCode()!=202&&cancel.statusCode()!=409)throw new AssertionError("Cleanup cancellation HTTP "+cancel.statusCode());
        }
        return scenario.waitFor(ref,"CANCELLED","FAILED","SHIPPED","DELIVERED").jsonPath().getString("state.status");
    }
    private void settle(OrderRef ref,String status){
        if(status.equals("SHIPPED")||status.equals("DELIVERED")){
            // Wait for the inventory projection before a later case measures stock baselines.
            await().alias("cleanup committed reservation "+ref.id()).atMost(Duration.ofSeconds(45))
                .until(()->"COMMITTED".equals(database.reservation(ref.id()).get("status"))
                    &&"COMMITTED".equals(database.order(ref.id()).get("reservation")));
        }else if(status.equals("CANCELLED")){
            database.assertCancelled(ref.id());
        }else if(status.equals("FAILED")){
            var reservation=database.reservation(ref.id());
            assertTrue(Set.of("REJECTED","RELEASED").contains(reservation.get("status")),"Failed order retained active inventory");
            var payment=database.payment(ref.id());
            if(!payment.isEmpty())assertEquals(((Number)payment.get("captured")).longValue(),((Number)payment.get("refunded")).longValue(),"Failed order retained money");
        }
    }
    @AfterMethod(alwaysRun=true) public void cleanup(ITestResult result){
        if(!result.isSuccess()&&result.getThrowable()!=null)TestFailureAnalyzer.attach(result.getName(),result.getThrowable());
        List<OrderRef> snapshot;
        synchronized(orders){snapshot=List.copyOf(orders);orders.clear();}
        List<Throwable> errors=new ArrayList<>();
        for(var ref:snapshot){try{settle(ref,terminal(ref));}catch(Throwable ex){errors.add(ex);}}
        if(!errors.isEmpty()){AssertionError ex=new AssertionError("Test-data cleanup failed");errors.forEach(ex::addSuppressed);throw ex;}
    }
}
