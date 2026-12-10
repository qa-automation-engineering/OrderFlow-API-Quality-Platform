package io.orderflow.automation;
import io.qameta.allure.Allure;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Instant;
public final class TestFailureAnalyzer {
    private TestFailureAnalyzer(){}
    public static void attach(String name,Throwable failure){
        StringWriter trace=new StringWriter();failure.printStackTrace(new PrintWriter(trace));
        String classification=failure instanceof AssertionError?"Assertion failure — application/test cause unconfirmed":failure.getClass().getName().contains("ConditionTimeout")?"Timing or availability issue — root cause unconfirmed":"Execution error — root cause unconfirmed";
        Allure.addAttachment("Failure analysis","text/plain","Test: "+name+"\nUTC: "+Instant.now()+"\nPreliminary: "+classification+"\n"+trace,".txt");
    }
}
