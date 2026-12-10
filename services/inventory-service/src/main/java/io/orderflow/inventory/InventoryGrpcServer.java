package io.orderflow.inventory;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.StreamObserver;
import io.orderflow.contract.inventory.v1.InventoryQueryGrpc;
import io.orderflow.contract.inventory.v1.StockRequest;
import io.orderflow.contract.inventory.v1.StockReply;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
@Component
public class InventoryGrpcServer implements SmartLifecycle {
    private final InventoryService inventory; private final int port; private Server server;
    public InventoryGrpcServer(InventoryService inventory,@Value("${orderflow.grpc.port:9090}") int port){this.inventory=inventory;this.port=port;}
    @Override public void start(){
        try{ server=NettyServerBuilder.forPort(port).addService(new InventoryQueryGrpc.InventoryQueryImplBase(){
            @Override public void getStock(StockRequest req,StreamObserver<StockReply> observer){
                if(req.getSku().isBlank()||req.getSku().length()>64){observer.onError(Status.INVALID_ARGUMENT.withDescription("Invalid SKU").asRuntimeException());return;}
                try{var stock=inventory.get(req.getSku());observer.onNext(StockReply.newBuilder().setSku(stock.sku()).setAvailable(stock.available()).setReserved(stock.reserved()).setSold(stock.sold()).build());observer.onCompleted();}
                catch(ResponseStatusException ex){observer.onError(Status.NOT_FOUND.withDescription("SKU not found").asRuntimeException());}
                catch(RuntimeException ex){observer.onError(Status.INTERNAL.withDescription("Inventory query failed").asRuntimeException());}
            }
        }).build().start();}catch(IOException ex){throw new IllegalStateException("gRPC startup failed",ex);}
    }
    @Override public void stop(){ if(server!=null){server.shutdown();try{if(!server.awaitTermination(5,TimeUnit.SECONDS))server.shutdownNow();}catch(InterruptedException ex){Thread.currentThread().interrupt();server.shutdownNow();}} }
    @Override public boolean isRunning(){return server!=null&&!server.isShutdown();}
}
