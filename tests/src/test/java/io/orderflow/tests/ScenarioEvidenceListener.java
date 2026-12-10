package io.orderflow.tests;
import org.testng.IExecutionListener;
import org.testng.ITestListener;
import org.testng.ITestResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Records actual invocation outcomes once across the entire TestNG execution. */
public class ScenarioEvidenceListener implements ITestListener,IExecutionListener {
    private static final Set<String> CATEGORIES=Set.of("functional","integration","contract","e2e","async","data","resilience","auth");
    private final Queue<Map<String,String>> results=new ConcurrentLinkedQueue<>();
    @Override public void onExecutionStart(){results.clear();}
    private void record(ITestResult result,String status){
        var categories=Arrays.stream(result.getMethod().getGroups()).filter(CATEGORIES::contains).toList();
        if(categories.size()!=1)throw new IllegalStateException("Each scenario must have exactly one primary category");
        String className=result.getTestClass().getName(),methodName=result.getMethod().getMethodName();
        String id=className+"#"+methodName;
        if(result.getParameters().length>0){
            try{
                byte[] digest=MessageDigest.getInstance("SHA-256").digest(Arrays.deepToString(result.getParameters()).getBytes(StandardCharsets.UTF_8));
                id+="-"+HexFormat.of().formatHex(digest).substring(0,16);
            }catch(Exception ex){throw new IllegalStateException(ex);}
        }
        results.add(Map.of("id",id,"class_name",className,"method_name",methodName,"category",categories.getFirst(),"status",status));
    }
    @Override public void onTestSuccess(ITestResult r){record(r,"PASS");}
    @Override public void onTestFailure(ITestResult r){record(r,"FAIL");}
    @Override public void onTestSkipped(ITestResult r){record(r,"SKIP");}
    @Override public void onTestFailedButWithinSuccessPercentage(ITestResult r){record(r,"FAIL");}
    @Override public void onExecutionFinish(){
        try{
            Path file=Path.of(System.getProperty("orderflow.evidence.file","target/scenario-results.json")).toAbsolutePath();
            Files.createDirectories(file.getParent());Path tmp=Files.createTempFile(file.getParent(),"scenario-results-",".tmp");
            try{
                new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(),results.stream().sorted(Comparator.comparing(r->r.get("id"))).toList());
                Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);
            }finally{Files.deleteIfExists(tmp);}
        }catch(Exception ex){throw new IllegalStateException("Cannot write real scenario evidence",ex);}
    }
}
