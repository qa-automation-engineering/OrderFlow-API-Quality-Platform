package io.orderflow.inventory;
import io.orderflow.domain.Inventory;
import io.orderflow.domain.Message;
import io.orderflow.runtime.MessageStore;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.data.redis.core.StringRedisTemplate;
import java.time.Duration;
import java.util.UUID;
import java.util.Set;
@Service
public class InventoryService {
    record StockView(String sku,long available,long reserved,long sold){}
    record ReservationView(UUID orderId,String sku,int quantity,String status){}
    private final JdbcTemplate db;private final MessageStore messages;private final StringRedisTemplate redis;
    public InventoryService(JdbcTemplate db,MessageStore messages,StringRedisTemplate redis){this.db=db;this.messages=messages;this.redis=redis;}
    @Transactional public void handle(Message m){
        if(!Set.of("RESERVE","RELEASE_RESERVATION","COMMIT_RESERVATION").contains(m.type())||!messages.accept(m))return;
        var existing=db.query("select order_id,sku,quantity,status from reservations where order_id=? for update",(r,i)->new ReservationView(r.getObject(1,UUID.class),r.getString(2),r.getInt(3),r.getString(4)),m.orderId());
        if(m.type().equals("RESERVE")){
            if(!existing.isEmpty())throw new IllegalStateException("Reservation already exists with another event ID");
            // Lock inventory row to serialize concurrent reservations against the same SKU.
            var stocks=db.query("select available,reserved,sold from stock where sku=? for update",(r,i)->new Inventory.Stock(r.getLong(1),r.getLong(2),r.getLong(3)),m.sku());
            boolean accepted=!stocks.isEmpty()&&stocks.getFirst().available()>=m.quantity();
            if(accepted)updateStock(m.sku(),Inventory.reserve(stocks.getFirst(),m.quantity()));
            db.update("insert into reservations(order_id,sku,quantity,status) values(?,?,?,?)",m.orderId(),m.sku(),m.quantity(),accepted?"HELD":"REJECTED");
            messages.event(m.next(accepted?"RESERVED":"RESERVATION_REJECTED"));
        }else{
            if(existing.isEmpty())throw new IllegalStateException("Reservation missing");var r=existing.getFirst();
            if(!r.sku.equals(m.sku())||r.quantity!=m.quantity()||!r.status.equals("HELD"))throw new IllegalStateException("Reservation mismatch");
            var stock=db.queryForObject("select available,reserved,sold from stock where sku=? for update",(rs,i)->new Inventory.Stock(rs.getLong(1),rs.getLong(2),rs.getLong(3)),m.sku());
            boolean release=m.type().equals("RELEASE_RESERVATION");
            updateStock(m.sku(),release?Inventory.release(stock,m.quantity()):Inventory.commit(stock,m.quantity()));
            db.update("update reservations set status=? where order_id=?",release?"RELEASED":"COMMITTED",m.orderId());
            messages.event(m.next(release?"RESERVATION_RELEASED":"RESERVATION_COMMITTED"));
        }
    }
    private void updateStock(String sku,Inventory.Stock stock){db.update("update stock set available=?,reserved=?,sold=? where sku=?",stock.available(),stock.reserved(),stock.sold(),sku);}
    public StockView get(String sku){return db.query("select sku,available,reserved,sold from stock where sku=?",(r,i)->new StockView(r.getString(1),r.getLong(2),r.getLong(3),r.getLong(4)),sku).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"SKU not found"));}
    public java.util.List<StockView> list(){return db.query("select sku,available,reserved,sold from stock order by sku",(r,i)->new StockView(r.getString(1),r.getLong(2),r.getLong(3),r.getLong(4)));}
    public java.util.Map<String,String> catalog(String sku){
        // Cache immutable catalog names only. Stock and reservation decisions always use PostgreSQL.
        String key = "catalog:v1:" + sku;
        String name = null;
        boolean cacheAvailable = true;
        try {
            name = redis.opsForValue().get(key);
        } catch (org.springframework.dao.DataAccessException ignored) {
            // Cache is optional. Do not retry a failed cache in the same request.
            cacheAvailable = false;
        }
        if (name == null) {
            name = db.query("select name from stock where sku=?", (r,i) -> r.getString(1), sku)
                    .stream().findFirst()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "SKU not found"));
            if (cacheAvailable) {
                try {
                    redis.opsForValue().set(key, name, Duration.ofMinutes(10));
                } catch (org.springframework.dao.DataAccessException ignored) {
                    // SQL result remains authoritative if cache population fails.
                }
            }
        }
        return java.util.Map.of("sku",sku,"name",name);
    }
    public ReservationView reservation(UUID id){return db.query("select order_id,sku,quantity,status from reservations where order_id=?",(r,i)->new ReservationView(r.getObject(1,UUID.class),r.getString(2),r.getInt(3),r.getString(4)),id).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Reservation not found"));}
}
