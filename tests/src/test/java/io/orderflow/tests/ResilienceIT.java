package io.orderflow.tests;
import io.orderflow.automation.FailureSimulationEngine;
import org.testng.annotations.Test;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;
import java.time.Duration;
import static org.testng.Assert.*;
import static org.awaitility.Awaitility.await;
public class ResilienceIT extends LabTest {
    private FailureSimulationEngine faults(){return new FailureSimulationEngine(Path.of(System.getProperty("orderflow.project", "..").toString()));}
    @Test(groups="resilience") public void R01_paymentUnavailableThenRestored(){
        var ref=new AtomicReference<io.orderflow.automation.ScenarioOrchestrator.OrderRef>();
        faults().withStopped("payment",()->{ref.set(create(data.ordinary()));scenario.waitFor(ref.get(),"PAYMENT_PENDING");});
        scenario.waitFor(ref.get(),"FULFILLING");
    }
    @Test(groups="resilience") public void R02_redisUnavailableAuthoritativeFallback(){
        faults().withStopped("redis",()->{
            long started = System.nanoTime();
            alice.get("/api/inventory/catalog/SKU-1").then().statusCode(200)
                    .body("name",org.hamcrest.Matchers.equalTo("Standard item"));
            org.testng.Assert.assertTrue(java.time.Duration.ofNanos(System.nanoTime()-started).toMillis()<5000,
                    "Authoritative SQL fallback must respond within five seconds");
        });
    }
    @Test(groups="resilience") public void R03_kafkaUnavailableOutboxRecovers(){
        var ref=new AtomicReference<io.orderflow.automation.ScenarioOrchestrator.OrderRef>();
        faults().withStopped("kafka",()->{ref.set(create(data.ordinary()));assertEquals(database.order(ref.get().id()).get("status"),"CREATED");assertTrue(database.reservation(ref.get().id()).isEmpty());assertTrue(database.payment(ref.get().id()).isEmpty());});
        scenario.waitFor(ref.get(),"FULFILLING");
    }
    @Test(groups="resilience") public void R04_deliveryServiceRestartRetainsState(){
        var r=ready();faults().restart("delivery");await().atMost(Duration.ofSeconds(60)).ignoreExceptions().until(()->ops.get("/api/deliveries/"+r.id()).statusCode()==200);assertEquals(database.delivery(r.id()).get("status"),"READY");scenario.cancelAndWait(r);database.assertCancelled(r.id());
    }
}
