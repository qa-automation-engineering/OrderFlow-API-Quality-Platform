package io.orderflow.pact;
import au.com.dius.pact.provider.junit5.HttpTestTarget;
import au.com.dius.pact.provider.junit5.PactVerificationContext;
import au.com.dius.pact.provider.junit5.PactVerificationInvocationContextProvider;
import au.com.dius.pact.provider.junitsupport.Provider;
import au.com.dius.pact.provider.junitsupport.State;
import au.com.dius.pact.provider.junitsupport.loader.PactFolder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestTemplate;
import org.junit.jupiter.api.extension.ExtendWith;
import org.apache.hc.core5.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.net.URI;
import static org.junit.jupiter.api.Assertions.assertEquals;
@Provider("orderflow-inventory")
@PactFolder("target/pacts")
public class CatalogProviderIT {
    private String auth(){String password=System.getenv("ALICE_PASSWORD");if(password==null||password.isBlank())throw new IllegalStateException("Local lab credential missing");return "Basic "+Base64.getEncoder().encodeToString(("alice:"+password).getBytes(StandardCharsets.UTF_8));}
    @BeforeEach void target(PactVerificationContext context){context.setTarget(new HttpTestTarget("127.0.0.1",8080,"/"));}
    @State("seeded SKU-1 catalog item exists") public void state()throws Exception{assertEquals("SKU-1",new CatalogConsumer(URI.create("http://127.0.0.1:8080")).catalog("SKU-1",auth()).sku());}
    @TestTemplate @ExtendWith(PactVerificationInvocationContextProvider.class) void verify(PactVerificationContext context,HttpRequest request){request.addHeader("Authorization",auth());context.verifyInteraction();}
}
