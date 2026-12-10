package io.orderflow.delivery;
import io.orderflow.domain.Delivery;
import io.orderflow.domain.Message;
import io.orderflow.runtime.MessageStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.UUID;
import java.util.Set;
@Service
public class DeliveryService {
    public record View(UUID orderId,UUID correlationId,String sku,int quantity,long amount,Delivery status){}
    private static final RowMapper<View> MAP=(r,i)->new View(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getString(3),r.getInt(4),r.getLong(5),Delivery.valueOf(r.getString(6)));
    private final JdbcTemplate db;private final MessageStore messages;
    public DeliveryService(JdbcTemplate db,MessageStore messages){this.db=db;this.messages=messages;}
    @Transactional public void handle(Message m){
        if(!Set.of("CREATE_DELIVERY","CANCEL_DELIVERY").contains(m.type())||!messages.accept(m))return;
        if(m.type().equals("CREATE_DELIVERY")){
            db.update("insert into deliveries(order_id,correlation_id,sku,quantity,amount,status) values(?,?,?,?,?,'READY')",m.orderId(),m.correlationId(),m.sku(),m.quantity(),m.amount());
            history(m.orderId(),m.id(),Delivery.READY);messages.event(m.next("DELIVERY_READY"));
        }else{
            View v=locked(m.orderId());
            if(!v.correlationId.equals(m.correlationId())||!v.sku.equals(m.sku())||v.quantity!=m.quantity()||v.amount!=m.amount())throw new IllegalStateException("Delivery command mismatch");
            if(v.status==Delivery.SHIPPED||v.status==Delivery.DELIVERED){messages.event(m.next("DELIVERY_CANCEL_REJECTED"));return;}
            Delivery status=v.status.cancel();update(v.orderId,status);history(v.orderId,m.id(),status);messages.event(m.next("DELIVERY_CANCELLED"));
        }
    }
    @Transactional public View ship(UUID id){return advance(id,true);}
    @Transactional public View deliver(UUID id){return advance(id,false);}
    private View advance(UUID id,boolean ship){
        View v=locked(id);Delivery next;
        try{next=ship?v.status.ship():v.status.deliver();}catch(IllegalStateException ex){throw new ResponseStatusException(HttpStatus.CONFLICT,"Delivery state conflict");}
        Message m=Message.root(v.orderId,v.correlationId,v.sku,v.quantity,v.amount).next(ship?"DELIVERY_SHIPPED":"DELIVERY_DELIVERED");
        update(id,next);history(id,m.id(),next);messages.event(m);
        return new View(v.orderId,v.correlationId,v.sku,v.quantity,v.amount,next);
    }
    private void update(UUID id,Delivery status){db.update("update deliveries set status=? where order_id=?",status.name(),id);}
    private void history(UUID id,UUID eventId,Delivery status){db.update("insert into delivery_history(order_id,event_id,status) values(?,?,?)",id,eventId,status.name());}
    private View locked(UUID id){return db.query("select order_id,correlation_id,sku,quantity,amount,status from deliveries where order_id=? for update",MAP,id).stream().findFirst().orElseThrow(DeliveryService::missing);}
    public View get(UUID id){return db.query("select order_id,correlation_id,sku,quantity,amount,status from deliveries where order_id=?",MAP,id).stream().findFirst().orElseThrow(DeliveryService::missing);}
    public Object history(UUID id){get(id);return db.queryForList("select status,created_at from delivery_history where order_id=? order by id",id);}
    private static ResponseStatusException missing(){return new ResponseStatusException(HttpStatus.NOT_FOUND,"Delivery not found");}
}
