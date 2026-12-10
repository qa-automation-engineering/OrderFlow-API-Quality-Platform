package io.orderflow.contract.inventory.v1;

import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.netty.shaded.io.grpc.netty.NettyChannelBuilder;
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder;
import io.grpc.stub.StreamObserver;
import org.testng.annotations.Test;
import java.net.InetSocketAddress;
import java.util.concurrent.TimeUnit;
import static org.testng.Assert.*;

/** Exercise the generated stub on the actual Netty transport, not an in-process substitute. */
public class GrpcTransportTest {
    @Test public void generatedClientAndServerUseCompatibleTransport() throws Exception {
        Server server = NettyServerBuilder.forAddress(new InetSocketAddress("127.0.0.1",0))
            .addService(new InventoryQueryGrpc.InventoryQueryImplBase() {
                @Override public void getStock(StockRequest request, StreamObserver<StockReply> observer) {
                    observer.onNext(StockReply.newBuilder().setSku(request.getSku()).setAvailable(7).setReserved(2).setSold(1).build());
                    observer.onCompleted();
                }
            }).build().start();
        ManagedChannel channel=null;
        try {
            channel=NettyChannelBuilder.forAddress("127.0.0.1",server.getPort()).usePlaintext().build();
            StockReply response=InventoryQueryGrpc.newBlockingStub(channel).withDeadlineAfter(5,TimeUnit.SECONDS)
                .getStock(StockRequest.newBuilder().setSku("SKU-test").build());
            assertEquals(response.getSku(),"SKU-test");
            assertEquals(response.getAvailable(),7L);
            assertEquals(response.getReserved(),2L);
            assertEquals(response.getSold(),1L);
        } finally {
            if(channel!=null){channel.shutdownNow();channel.awaitTermination(5,TimeUnit.SECONDS);}
            server.shutdownNow();server.awaitTermination(5,TimeUnit.SECONDS);
        }
    }
}
