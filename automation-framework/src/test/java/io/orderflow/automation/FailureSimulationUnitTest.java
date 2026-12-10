package io.orderflow.automation;

import org.testng.annotations.*;
import java.nio.file.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.mockito.Mockito.*;
import static org.testng.Assert.*;

public class FailureSimulationUnitTest {
    private Path root;
    @BeforeMethod public void setup()throws IOException{
        root=Files.createTempDirectory("orderflow-fault-unit-");Files.writeString(root.resolve("docker-compose.yml"),"# isolated test fixture");
        Files.createDirectory(root.resolve("contracts"));Files.writeString(root.resolve("contracts/event-envelope.schema.json"),"{}");
    }
    @AfterMethod(alwaysRun=true) public void cleanup()throws IOException{
        try(var paths=Files.walk(root)){for(var p:paths.sorted(Comparator.reverseOrder()).toList())Files.deleteIfExists(p);}
    }
    private Process completed(int code)throws InterruptedException{
        Process p=mock(Process.class);when(p.waitFor(90,TimeUnit.SECONDS)).thenReturn(true);when(p.exitValue()).thenReturn(code);return p;
    }
    @Test public void restartsOnlyAllowedService()throws Exception{
        var commands=new ArrayList<String>();var p=completed(0);var engine=new FailureSimulationEngine(root,(path,action,service)->{assertEquals(path,root);commands.add(action+":"+service);return p;});
        engine.restart("payment");expectThrows(IllegalArgumentException.class,()->engine.restart("unrelated"));
        assertEquals(commands,List.of("restart:payment"));
    }
    @Test public void alwaysRestoresAfterAssertion()throws Exception{
        var commands=new ArrayList<String>();var p=completed(0);var engine=new FailureSimulationEngine(root,(path,action,service)->{commands.add(action);return p;});
        AssertionError original=new AssertionError("case failed");
        assertSame(expectThrows(AssertionError.class,()->engine.withStopped("inventory",()->{throw original;})),original);
        assertEquals(commands,List.of("stop","start"));
        commands.clear();engine.withStopped("inventory",()->commands.add("test"));assertEquals(commands,List.of("stop","test","start"));
    }
    @Test public void recoveryErrorDoesNotMaskOriginalAssertion()throws Exception{
        var stop=completed(0);var start=completed(1);var engine=new FailureSimulationEngine(root,(path,action,service)->action.equals("stop")?stop:start);
        var failure=expectThrows(AssertionError.class,()->engine.withStopped("inventory",()->{throw new AssertionError("original");}));
        assertEquals(failure.getMessage(),"original");assertEquals(failure.getSuppressed().length,1);
        expectThrows(IllegalStateException.class,()->engine.withStopped("inventory",()->{}));
    }
    @Test public void timeoutTerminatesChild()throws Exception{
        Process p=mock(Process.class);when(p.waitFor(90,TimeUnit.SECONDS)).thenReturn(false);
        var engine=new FailureSimulationEngine(root,(path,action,service)->p);
        expectThrows(IllegalStateException.class,()->engine.restart("order"));verify(p).destroyForcibly();
    }
    @Test public void interruptPreservedAndChildTerminated()throws Exception{
        Process p=mock(Process.class);when(p.waitFor(90,TimeUnit.SECONDS)).thenThrow(new InterruptedException("fixture"));
        var engine=new FailureSimulationEngine(root,(path,action,service)->p);
        try{expectThrows(IllegalStateException.class,()->engine.restart("order"));assertTrue(Thread.currentThread().isInterrupted());verify(p).destroyForcibly();}
        finally{Thread.interrupted();}
    }
    @Test public void processLaunchFailureRetainsCause(){
        IOException failure=new IOException("local fixture");var engine=new FailureSimulationEngine(root,(path,action,service)->{throw failure;});
        assertSame(expectThrows(IllegalStateException.class,()->engine.restart("order")).getCause(),failure);
    }
    @Test public void rejectsOutsideRepository()throws IOException{
        Path missing=root.resolve("missing");expectThrows(IllegalArgumentException.class,()->new FailureSimulationEngine(missing));
        Files.createDirectory(missing);Files.writeString(missing.resolve("docker-compose.yml"),"fixture");
        expectThrows(IllegalArgumentException.class,()->new FailureSimulationEngine(missing));
    }
}
