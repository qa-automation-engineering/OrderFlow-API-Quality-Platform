package io.orderflow.automation;

import com.sun.net.httpserver.HttpServer;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.restassured.RestAssured;
import org.testng.annotations.Test;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.testng.Assert.*;

/** Actual REST Assured/Groovy/HTTP serialization integration, on an ephemeral loopback socket. */
public class HttpTransportTest {
    @Test public void actualGetAndPostUseCompatibleTransport() throws Exception {
        var requestBody=new AtomicReference<String>();
        var correlationHeader=new AtomicReference<String>();
        var idempotencyHeader=new AtomicReference<String>();
        var authHeader=new AtomicReference<String>();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/health",exchange->{
            byte[] body="{\"status\":\"UP\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type","application/json");
            exchange.sendResponseHeaders(200,body.length);
            try(var out=exchange.getResponseBody()){out.write(body);}
        });
        server.createContext("/api/orders",exchange->{
            try(var in=exchange.getRequestBody()){requestBody.set(new String(in.readAllBytes(),StandardCharsets.UTF_8));}
            correlationHeader.set(exchange.getRequestHeaders().getFirst("X-Correlation-ID"));
            idempotencyHeader.set(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
            authHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] body="{\"accepted\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type","application/json");
            exchange.sendResponseHeaders(201,body.length);
            try(var out=exchange.getResponseBody()){out.write(body);}
        });
        server.start();
        try{
            var env=new Environment(URI.create("http://127.0.0.1:8080"),"alice-fixture","bob-fixture","ops-fixture","reader-fixture");
            var endpoint=URI.create("http://127.0.0.1:"+server.getAddress().getPort());
            var anonymous=new ApiClient(env,ApiClient.Identity.ANONYMOUS,RestAssured::given,endpoint);
            assertEquals(anonymous.get("/health").then().statusCode(200).extract().path("status"),"UP");
            var client=new ApiClient(env,ApiClient.Identity.ALICE,RestAssured::given,endpoint);
            UUID correlation=UUID.randomUUID();
            var response=client.post("/api/orders",Map.of("sku","SKU-1","quantity",2,"unitPrice",123),"fixture-key",correlation);
            assertEquals(response.statusCode(),201);assertTrue(response.jsonPath().getBoolean("accepted"));
            var json=new ObjectMapper().readTree(requestBody.get());
            assertEquals(json.get("sku").asText(),"SKU-1");assertEquals(json.get("quantity").asInt(),2);assertEquals(json.get("unitPrice").asInt(),123);
            assertEquals(correlationHeader.get(),correlation.toString());assertEquals(idempotencyHeader.get(),"fixture-key");
            assertEquals(authHeader.get(),"Basic "+Base64.getEncoder().encodeToString("alice:alice-fixture".getBytes(StandardCharsets.UTF_8)));
        }finally{server.stop(0);}
    }
    @Test public void fixtureTransportCannotUseNonLoopbackUri(){
        var env=new Environment(URI.create("http://127.0.0.1:8080"),"a","b","c","d");
        for(String invalid:List.of("https://127.0.0.1:1234","http://example.invalid:1234","http://localhost","http://user@localhost:1234","http://localhost:1234/path","http://localhost:1234?x=1","http://localhost:1234#fragment"))
            expectThrows(IllegalArgumentException.class,()->new ApiClient(env,ApiClient.Identity.ANONYMOUS,RestAssured::given,URI.create(invalid)));
    }
}
