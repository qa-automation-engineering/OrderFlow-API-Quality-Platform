package io.orderflow.tests;
import org.testng.ITestListener;
import org.testng.ITestResult;
import org.testng.ITestContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
public class ScenarioEvidenceListener implements ITestListener {
    private static final Set<String> CATEGORIES=Set.of("functional","integration","contract","e2e","async","data","resilience","auth");
    private final Queue<Map<String,String>> results=new ConcurrentLinkedQueue<>();
    private void record(ITestResult result,String status){
        var categories=Arrays.stream(result.getMethod().getGroups()).filter(CATEGORIES::contains).toList();
        if(categories.size()!=1)throw new IllegalStateException("Each scenario must have exactly one primary category");
        String id=result.getTestClass().getName()+"#"+result.getMethod().getMethodName();
        if(result.getParameters().length>0){try{id+="-"+HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Arrays.deepToString(result.getParameters()).getBytes(StandardCharsets.UTF_8))).substring(0,16);}catch(Exception ex){throw new IllegalStateException(ex);}}
        results.add(Map.of("id",id,"category",categories.getFirst(),"status",status));
    }
    @Override public void onTestSuccess(ITestResult r){record(r,"PASS");}
    @Override public void onTestFailure(ITestResult r){record(r,"FAIL");}
    @Override public void onTestSkipped(ITestResult r){record(r,"SKIP");}
    @Override public void onFinish(ITestContext context){
        try{Path file=Path.of(System.getProperty("orderflow.evidence.file","target/scenario-results.json"));Files.createDirectories(file.toAbsolutePath().getParent());new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(file.toFile(),results);}
        catch(Exception ex){throw new IllegalStateException("Cannot write real scenario evidence",ex);}
    }
}
