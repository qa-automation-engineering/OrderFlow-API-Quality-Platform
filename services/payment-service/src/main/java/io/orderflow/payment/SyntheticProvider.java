package io.orderflow.payment;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
@Component
public class SyntheticProvider {
    public enum Result { APPROVED, DECLINED, UNCERTAIN }
    private final URI base; private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    public SyntheticProvider(@Value("${orderflow.payment-provider}") String url){base=URI.create(url);}
    public Result capture(UUID id,long amount){return call("capture",id,amount,true);}
    public Result reconcile(UUID id,long amount){return call("reconcile",id,amount,false);}
    private Result call(String operation,UUID id,long amount,boolean capture){
        URI uri=base.resolve("/"+operation+"?orderId="+id+"&amount="+amount);
        var builder=HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(2)).header("Idempotency-Key",id.toString());
        HttpRequest request=(capture?builder.POST(HttpRequest.BodyPublishers.noBody()):builder.GET()).build();
        try{var r=http.send(request,HttpResponse.BodyHandlers.ofString());if(r.statusCode()!=200)return Result.UNCERTAIN;return Result.valueOf(r.body().trim());}
        catch(InterruptedException ex){Thread.currentThread().interrupt();throw new IllegalStateException("Provider call interrupted",ex);}
        catch(java.io.IOException|IllegalArgumentException ex){return Result.UNCERTAIN;}
    }
}
