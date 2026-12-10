package io.orderflow.automation;

import org.testng.annotations.*;
import org.awaitility.core.ConditionTimeoutException;
import java.net.URI;
import java.time.Instant;
import java.util.*;
import static org.testng.Assert.*;

public class EnvironmentAndDiagnosticsUnitTest {
    private Map<String,String> values(){return new HashMap<>(Map.of("ALICE_PASSWORD","alice-fixture","BOB_PASSWORD","bob-fixture","OPS_PASSWORD","ops-fixture","DB_READER_PASSWORD","reader-fixture"));}
    @Test public void defaultAndExplicitBaseAreSupported(){
        var env=Environment.load(values());assertEquals(env.base(),URI.create("http://127.0.0.1:8080"));
        var v=values();v.put("ORDERFLOW_BASE_URL","http://localhost:8080");assertEquals(Environment.load(v).base().getHost(),"localhost");
        for(String password:v.values())if(password.endsWith("-fixture"))assertFalse(env.toString().contains(password));
    }
    @Test public void missingAndBlankCredentialsRejected(){
        for(String key:values().keySet()){
            var missing=values();missing.remove(key);assertTrue(expectThrows(IllegalStateException.class,()->Environment.load(missing)).getMessage().endsWith(key));
            var blank=values();blank.put(key," ");expectThrows(IllegalStateException.class,()->Environment.load(blank));
        }
    }
    @DataProvider public Object[][] badBases(){return new Object[][]{{"http:/path"},{"http://localhost:8080?x=1"},{"http://localhost:8080#f"},{"http://localhost:8080/"}};}
    @Test(dataProvider="badBases") public void invalidUri(String uri){expectThrows(IllegalArgumentException.class,()->new Environment(URI.create(uri),"a","b","c","d"));}
    @Test public void constructorRejectsMissingCredential(){
        URI base=URI.create("http://localhost:8080");
        for(int i=0;i<4;i++){String[] p={"a","b","c","d"};p[i]=null;expectThrows(IllegalArgumentException.class,()->new Environment(base,p[0],p[1],p[2],p[3]));p[i]=" ";expectThrows(IllegalArgumentException.class,()->new Environment(base,p[0],p[1],p[2],p[3]));}
    }
    @Test public void diagnosisDoesNotClaimUnconfirmedRootCause(){
        Instant now=Instant.parse("2026-01-01T00:00:00Z");
        String a=TestFailureAnalyzer.describe("sample",new AssertionError("expected mismatch"),now);
        assertTrue(a.contains("Assertion failure"));assertTrue(a.contains("cause unconfirmed"));assertTrue(a.contains("expected mismatch"));assertTrue(a.contains(now.toString()));
        assertTrue(TestFailureAnalyzer.describe("timing",new ConditionTimeoutException("timed out"),now).contains("Timing or availability issue"));
        assertTrue(TestFailureAnalyzer.describe("generic",new IllegalStateException("fixture"),now).contains("Execution error"));
        TestFailureAnalyzer.attach("sample",new AssertionError("fixture"));
    }
}
