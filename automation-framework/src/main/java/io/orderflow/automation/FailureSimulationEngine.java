package io.orderflow.automation;

import java.nio.file.Path;
import java.nio.file.Files;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.io.IOException;

/** Controlled faults within this repository's Docker Compose lab only. */
public final class FailureSimulationEngine {
    private static final Set<String> SERVICES=Set.of("order","inventory","payment","delivery","notification","redis","kafka","payment-provider","notification-provider");
    @FunctionalInterface interface ProcessStarter {Process start(Path project,String action,String service)throws IOException;}
    private final Path project;
    private final ProcessStarter starter;
    public FailureSimulationEngine(Path project){this(project,FailureSimulationEngine::startLocal);}
    FailureSimulationEngine(Path project,ProcessStarter starter){
        this.project=project.toAbsolutePath().normalize();this.starter=starter;
        if(!Files.isRegularFile(this.project.resolve("docker-compose.yml"))
            ||!Files.isRegularFile(this.project.resolve("contracts/event-envelope.schema.json")))
            throw new IllegalArgumentException("OrderFlow repository required");
    }
    public void withStopped(String service,Runnable test){
        validate(service);
        Throwable original=null;
        try{command("stop",service);test.run();}
        catch(RuntimeException|Error failure){original=failure;throw failure;}
        finally{
            try{command("start",service);}
            catch(RuntimeException|Error recovery){if(original!=null)original.addSuppressed(recovery);else throw recovery;}
        }
    }
    public void restart(String service){validate(service);command("restart",service);}
    private static void validate(String service){if(!SERVICES.contains(service))throw new IllegalArgumentException("Service is outside the fault allowlist");}
    private static Process startLocal(Path project,String action,String service)throws IOException{
        return new ProcessBuilder("docker","compose","--project-directory",project.toString(),"-f",project.resolve("docker-compose.yml").toString(),action,service)
            .directory(project.toFile()).inheritIO().start();
    }
    private void command(String action,String service){
        Process p=null;
        try{
            p=starter.start(project,action,service);
            if(!p.waitFor(90,TimeUnit.SECONDS)){p.destroyForcibly();throw new IllegalStateException("Local fault command timed out");}
            if(p.exitValue()!=0)throw new IllegalStateException("Local fault command failed: "+action+" "+service);
        }catch(InterruptedException ex){
            if(p!=null)p.destroyForcibly();Thread.currentThread().interrupt();throw new IllegalStateException("Fault command interrupted",ex);
        }catch(IOException ex){throw new IllegalStateException("Docker Compose is required",ex);}
    }
}
