package io.orderflow.automation;
import io.restassured.RestAssured;
import io.restassured.config.RestAssuredConfig;
import io.restassured.config.HttpClientConfig;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import io.qameta.allure.Allure;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
/** Per-request configuration: no global RestAssured state, no logging of credentials. */
public final class ApiClient {
    public enum Identity { ALICE, BOB, OPS, ANONYMOUS }
    private final Environment env; private final Identity identity;
    public ApiClient(Environment env,Identity identity){this.env=env;this.identity=identity;}
    private RequestSpecification request(UUID correlation){
        var r=RestAssured.given().baseUri(env.base().toString()).config(RestAssuredConfig.config().httpClient(HttpClientConfig.httpClientConfig().setParam("http.connection.timeout",3000).setParam("http.socket.timeout",10000))).header("X-Correlation-ID",correlation.toString()).accept("application/json");
        return switch(identity){case ALICE->r.auth().preemptive().basic("alice",env.alice());case BOB->r.auth().preemptive().basic("bob",env.bob());case OPS->r.auth().preemptive().basic("ops",env.ops());case ANONYMOUS->r;};
    }
    private static void validatePath(String path){if(!path.startsWith("/api/")&&!path.equals("/health")||path.contains("..")||path.contains("://")||path.contains("\\"))throw new IllegalArgumentException("Only lab API paths allowed");}
    public Response get(String path){return get(path,Map.of());}
    public Response get(String path,Map<String,?> query){validatePath(path);UUID correlation=UUID.randomUUID();var result=request(correlation).queryParams(query).get(path);return attach("GET",path,correlation,result);}
    public Response post(String path,Object body,String key,UUID correlation){
        validatePath(path);var r=request(correlation).contentType("application/json");if(key!=null)r.header("Idempotency-Key",key);if(body!=null)r.body(body);
        return attach("POST",path,correlation,r.post(path));
    }
    public Response post(String path){return post(path,null,null,UUID.randomUUID());}
    private static Response attach(String method,String path,UUID correlation,Response response){
        String body=response.asString();if(body.length()>16000)body=body.substring(0,16000)+"\n[truncated]";
        Allure.addAttachment("API "+method+" "+path,"text/plain","Correlation: "+correlation+"\nStatus: "+response.statusCode()+"\n"+body,".txt");
        return response;
    }
}
