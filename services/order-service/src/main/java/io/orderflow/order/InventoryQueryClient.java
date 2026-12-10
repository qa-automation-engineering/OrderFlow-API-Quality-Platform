package io.orderflow.order;
import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import io.grpc.StatusRuntimeException;
import io.orderflow.contract.inventory.v1.InventoryQueryGrpc;
import io.orderflow.contract.inventory.v1.StockRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.TimeUnit;
@Component
public class InventoryQueryClient {
    public record Availability(String sku,long available,long reserved,long sold){}
    private final ManagedChannel channel; private final InventoryQueryGrpc.InventoryQueryBlockingStub stub;
    public InventoryQueryClient(@Value("${orderflow.grpc.inventory-host:inventory}") String host,@Value("${orderflow.grpc.inventory-port:9090}") int port){channel=ManagedChannelBuilder.forAddress(host,port).usePlaintext().build();stub=InventoryQueryGrpc.newBlockingStub(channel);}
    public Availability get(String sku){
        try{var stock=stub.withDeadlineAfter(2,TimeUnit.SECONDS).getStock(StockRequest.newBuilder().setSku(sku).build());return new Availability(stock.getSku(),stock.getAvailable(),stock.getReserved(),stock.getSold());}
        catch(StatusRuntimeException ex){var code=ex.getStatus().getCode();throw new ResponseStatusException(code==io.grpc.Status.Code.NOT_FOUND?HttpStatus.NOT_FOUND:code==io.grpc.Status.Code.INVALID_ARGUMENT?HttpStatus.BAD_REQUEST:HttpStatus.SERVICE_UNAVAILABLE,"Inventory query unavailable");}
    }
    @PreDestroy public void close(){channel.shutdown();try{if(!channel.awaitTermination(5,TimeUnit.SECONDS))channel.shutdownNow();}catch(InterruptedException ex){Thread.currentThread().interrupt();channel.shutdownNow();}}
}
