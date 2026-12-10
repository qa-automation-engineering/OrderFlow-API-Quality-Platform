package io.orderflow.pact;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Set;
/** Minimal typed consumer for the catalog contract; used by Pact consumer tests. */
public final class CatalogConsumer {
    public record Catalog(String sku,String name){}
    private final URI base;private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    public CatalogConsumer(URI base){if(!Set.of("localhost","127.0.0.1").contains(base.getHost()))throw new IllegalArgumentException("Local contract lab required");this.base=base;}
    public Catalog catalog(String sku,String authorization)throws Exception{
        if(!sku.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}"))throw new IllegalArgumentException("Invalid SKU");
        var b=HttpRequest.newBuilder(base.resolve("/api/inventory/catalog/"+sku)).header("Accept","application/json").timeout(Duration.ofSeconds(5));if(authorization!=null)b.header("Authorization",authorization);
        var response=http.send(b.GET().build(),HttpResponse.BodyHandlers.ofString());if(response.statusCode()!=200)throw new IllegalStateException("Catalog request failed: "+response.statusCode());
        return new ObjectMapper().readValue(response.body(),Catalog.class);
    }
}
