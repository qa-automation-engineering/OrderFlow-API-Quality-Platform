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
    protected Environment env;protected ApiClient alice,bob,ops,anonymous;protected TestDataFactory data;protected ScenarioOrchestrator scenario;protected DatabaseConsistencyEngine database;protected KafkaEventValidator kafka;
    private final List<OrderRef> orders=new ArrayList<>();
    @BeforeClass(alwaysRun=true) public void configure(){
        env=Environment.load();alice=new ApiClient(env,ApiClient.Identity.ALICE);bob=new ApiClient(env,ApiClient.Identity.BOB);ops=new ApiClient(env,ApiClient.Identity.OPS);anonymous=new ApiClient(env,ApiClient.Identity.ANONYMOUS);data=new TestDataFactory(20261210L);scenario=new ScenarioOrchestrator(alice,ops);database=new DatabaseConsistencyEngine(env);kafka=new KafkaEventValidator();
        await().atMost(Duration.ofSeconds(40)).pollInterval(Duration.ofSeconds(1)).ignoreExceptions().until(()->anonymous.get("/health").statusCode()==200);
    }
    protected OrderRef create(String sku,int quantity,long price){return create(data.order(sku,quantity,price));}
    protected OrderRef create(TestDataFactory.OrderInput input){var order=scenario.create(input);orders.add(order);return order;}
    protected void track(OrderRef ref){orders.add(ref);}
    protected OrderRef ready(){var ref=create(data.ordinary());scenario.waitFor(ref,"FULFILLING");return ref;}
    @AfterMethod(alwaysRun=true) public void cleanup(ITestResult result){
        if(!result.isSuccess()&&result.getThrowable()!=null)TestFailureAnalyzer.attach(result.getName(),result.getThrowable());
        List<Throwable> errors=new ArrayList<>();
        for(var ref:orders){try{
            var r=alice.get("/api/orders/"+ref.id());r.then().statusCode(200);String status=r.jsonPath().getString("state.status");
            if(Set.of("DELIVERED","SHIPPED","FAILED","CANCELLED").contains(status))continue;
            if(status.equals("CANCELLATION_PENDING")){scenario.waitFor(ref,"FAILED","CANCELLED");continue;}
            var cancel=alice.post("/api/orders/"+ref.id()+"/cancel");
            if(cancel.statusCode()!=202&&cancel.statusCode()!=409)throw new AssertionError("Cleanup cancellation HTTP "+cancel.statusCode());
            scenario.waitFor(ref,"CANCELLED","FAILED","SHIPPED","DELIVERED");
        }catch(Throwable ex){errors.add(ex);}}
        orders.clear();if(!errors.isEmpty()){AssertionError ex=new AssertionError("Test-data cleanup failed");errors.forEach(ex::addSuppressed);throw ex;}
    }
}
