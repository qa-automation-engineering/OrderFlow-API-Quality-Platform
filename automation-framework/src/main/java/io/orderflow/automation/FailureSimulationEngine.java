package io.orderflow.automation;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.io.IOException;
/** Controlled faults within this repository's Docker Compose lab only. */
public final class FailureSimulationEngine {
    private static final Set<String> SERVICES=Set.of("order","inventory","payment","delivery","notification","redis","kafka","payment-provider");
    private final Path project;
    public FailureSimulationEngine(Path project){this.project=project.toAbsolutePath().normalize();if(!Files.isRegularFile(this.project.resolve("docker-compose.yml"))||!Files.isRegularFile(this.project.resolve("contracts/event-envelope.schema.json")))throw new IllegalArgumentException("OrderFlow repository required");}
    public void withStopped(String service,Runnable test){
        if(!SERVICES.contains(service))throw new IllegalArgumentException("Service is outside the fault allowlist");
        try{command("stop",service);test.run();}finally{command("start",service);}
    }
    public void restart(String service){if(!SERVICES.contains(service))throw new IllegalArgumentException("Unknown service");command("restart",service);}
    private void command(String action,String service){
        Process p=null;try{
            p=new ProcessBuilder("docker","compose","--project-directory",project.toString(),"-f",project.resolve("docker-compose.yml").toString(),action,service).directory(project.toFile()).inheritIO().start();
            if(!p.waitFor(90,TimeUnit.SECONDS)){p.destroyForcibly();throw new IllegalStateException("Local fault command timed out");}if(p.exitValue()!=0)throw new IllegalStateException("Local fault command failed: "+action+" "+service);
        }catch(InterruptedException ex){if(p!=null)p.destroyForcibly();Thread.currentThread().interrupt();throw new IllegalStateException("Fault command interrupted",ex);}catch(IOException ex){throw new IllegalStateException("Docker Compose is required",ex);}
    }
}
