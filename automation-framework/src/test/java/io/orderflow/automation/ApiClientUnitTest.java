package io.orderflow.automation;

import io.restassured.builder.ResponseBuilder;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import io.restassured.specification.AuthenticationSpecification;
import io.restassured.specification.PreemptiveAuthSpec;
import org.testng.annotations.*;
import java.net.URI;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.testng.Assert.*;

public class ApiClientUnitTest {
    private static final Environment ENV=new Environment(URI.create("http://127.0.0.1:8080"),"alice-test","bob-test","ops-test","reader-test");
    private RequestSpecification request;
    private AuthenticationSpecification auth;
    private PreemptiveAuthSpec preemptive;
    private Response response;
    @BeforeMethod public void setup(){
        request=mock(RequestSpecification.class,RETURNS_SELF);
        auth=mock(AuthenticationSpecification.class);preemptive=mock(PreemptiveAuthSpec.class);
        when(request.auth()).thenReturn(auth);when(auth.preemptive()).thenReturn(preemptive);
        when(preemptive.basic(anyString(),anyString())).thenReturn(request);
        response=new ResponseBuilder().setStatusCode(200).setContentType("application/json").setBody("{\"status\":\"UP\"}").build();
        when(request.get("/api/orders")).thenReturn(response);when(request.get("/health")).thenReturn(response);
        when(request.post("/api/orders")).thenReturn(response);when(request.post("/api/orders/1/cancel")).thenReturn(response);
    }
    private ApiClient api(ApiClient.Identity id){return new ApiClient(ENV,id,()->request);}
    @DataProvider public Object[][] identities(){return new Object[][]{{ApiClient.Identity.ALICE,"alice","alice-test"},{ApiClient.Identity.BOB,"bob","bob-test"},{ApiClient.Identity.OPS,"ops","ops-test"}};}
    @Test(dataProvider="identities") public void identitySelectsOnlyExpectedCredential(ApiClient.Identity id,String username,String password){
        assertSame(api(id).get("/api/orders",Map.of("limit",3)),response);
        verify(preemptive).basic(username,password);
        verify(request).baseUri(ENV.base().toString());verify(request).queryParams(Map.of("limit",3));
    }
    @Test public void anonymousHealthDoesNotAuthenticate(){
        assertSame(api(ApiClient.Identity.ANONYMOUS).get("/health"),response);verify(request,never()).auth();
    }
    @Test public void postPropagatesCorrelationAndIdempotency(){
        UUID correlation=UUID.randomUUID();var body=Map.of("sku","SKU-1","quantity",1,"unitPrice",100);
        assertSame(api(ApiClient.Identity.ALICE).post("/api/orders",body,"key-1",correlation),response);
        verify(request).header("Idempotency-Key","key-1");verify(request).header("X-Correlation-ID",correlation.toString());
        verify(request).body(body);verify(request).contentType("application/json");
    }
    @Test public void bodylessPostDoesNotInventIdempotencyKey(){
        api(ApiClient.Identity.ALICE).post("/api/orders/1/cancel");
        verify(request,never()).header(eq("Idempotency-Key"),any());verify(request,never()).body(any(Object.class));
    }
    @Test public void longResponseStillReturnsOriginalPayload(){
        var large=new ResponseBuilder().setStatusCode(200).setContentType("text/plain").setBody("x".repeat(17000)).build();
        when(request.get("/api/orders")).thenReturn(large);
        assertEquals(api(ApiClient.Identity.OPS).get("/api/orders").asString().length(),17000);
    }
    @DataProvider public Object[][] badPaths(){return new Object[][]{{null},{"/other"},{"/api/../private"},{"/api/http://invalid"},{"/api/a\\b"}};}
    @Test(dataProvider="badPaths",expectedExceptions=IllegalArgumentException.class) public void rejectsInvalidLabPath(String path){
        new ApiClient(ENV,ApiClient.Identity.ANONYMOUS).get(path);
    }
    @Test public void invalidPostRejectedBeforeTransport(){
        expectThrows(IllegalArgumentException.class,()->api(ApiClient.Identity.ALICE).post("/outside"));verifyNoInteractions(request);
    }
}
