package io.orderflow.automation;

import io.qameta.allure.Allure;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Instant;

public final class TestFailureAnalyzer {
    private TestFailureAnalyzer(){}
    static String describe(String name,Throwable failure,Instant time){
        StringWriter trace=new StringWriter();failure.printStackTrace(new PrintWriter(trace));
        String classification=failure instanceof AssertionError?"Assertion failure — application/test cause unconfirmed":
                failure.getClass().getName().contains("ConditionTimeout")?"Timing or availability issue — root cause unconfirmed":
                "Execution error — root cause unconfirmed";
        return "Test: "+name+"\nUTC: "+time+"\nPreliminary: "+classification+"\n"+trace;
    }
    public static void attach(String name,Throwable failure){
        Allure.addAttachment("Failure analysis","text/plain",describe(name,failure,Instant.now()),".txt");
    }
}
