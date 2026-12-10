package io.orderflow.pact;
import au.com.dius.pact.consumer.MockServer;
import au.com.dius.pact.consumer.dsl.PactDslWithProvider;
import au.com.dius.pact.consumer.dsl.PactDslJsonBody;
import au.com.dius.pact.consumer.junit5.PactConsumerTest;
import au.com.dius.pact.consumer.junit5.PactTestFor;
import au.com.dius.pact.core.model.V4Pact;
import au.com.dius.pact.core.model.PactSpecVersion;
import au.com.dius.pact.core.model.annotations.Pact;
import org.junit.jupiter.api.Test;
import java.net.URI;
import static org.junit.jupiter.api.Assertions.assertEquals;
@PactConsumerTest
@PactTestFor(providerName="orderflow-inventory",hostInterface="127.0.0.1",pactVersion=PactSpecVersion.V4)
public class CatalogConsumerTest {
    @Pact(consumer="orderflow-catalog-client",provider="orderflow-inventory")
    public V4Pact catalog(PactDslWithProvider builder){
        return builder.given("seeded SKU-1 catalog item exists").uponReceiving("read catalog item").path("/api/inventory/catalog/SKU-1").method("GET").willRespondWith().status(200).headers(java.util.Map.of("Content-Type","application/json")).body(new PactDslJsonBody().stringValue("sku","SKU-1").stringValue("name","Standard item")).toPact(V4Pact.class);
    }
    @Test void consumesCatalog(MockServer server)throws Exception{var item=new CatalogConsumer(URI.create("http://127.0.0.1:"+server.getPort())).catalog("SKU-1",null);assertEquals("SKU-1",item.sku());assertEquals("Standard item",item.name());}
}
