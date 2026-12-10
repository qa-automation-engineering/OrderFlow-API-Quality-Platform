package io.orderflow.automation;
import java.util.Map;
import java.util.UUID;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicLong;
/** Unique run namespace with deterministic per-index payload generation. */
public final class TestDataFactory {
    public record OrderInput(String sku,int quantity,long unitPrice,String key,UUID correlation) {
        public Map<String,Object> body(){return Map.of("sku",sku,"quantity",quantity,"unitPrice",unitPrice);}
        public long amount(){return Math.multiplyExact(quantity,unitPrice);}
    }
    private final String run=UUID.randomUUID().toString().replace("-","");
    private final long seed;private final AtomicLong sequence=new AtomicLong();
    public TestDataFactory(long seed){this.seed=seed;}
    public String key(){return "run-"+run+"-"+sequence.incrementAndGet();}
    public OrderInput order(String sku,int quantity,long unitPrice){return new OrderInput(sku,quantity,unitPrice,key(),UUID.randomUUID());}
    public OrderInput ordinary(){long i=sequence.get();var r=new SplittableRandom(seed+i);return order("SKU-1",1+r.nextInt(3),100+r.nextInt(200));}
}
