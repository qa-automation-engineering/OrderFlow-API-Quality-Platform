package io.orderflow.order;
import io.orderflow.domain.OrderRequest;
import io.orderflow.domain.OrderSaga;
import io.orderflow.domain.Message;
import io.orderflow.runtime.MessageStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.UUID;
import java.util.List;
import static io.orderflow.domain.OrderSaga.*;
@Service
public class OrderService {
    public record Order(UUID id,String owner,String sku,int quantity,long unitPrice,UUID correlationId,State state,long version) {
        long total(){ return Math.multiplyExact(quantity,unitPrice); }
    }
    public record Creation(Order order,boolean created) {}
    private final JdbcTemplate db; private final MessageStore messages;
    public OrderService(JdbcTemplate db,MessageStore messages){this.db=db;this.messages=messages;}
    static final RowMapper<Order> MAPPER=(r,i)->new Order(r.getObject("id",UUID.class),r.getString("owner"),r.getString("sku"),r.getInt("quantity"),r.getLong("unit_price"),r.getObject("correlation_id",UUID.class),new State(Status.valueOf(r.getString("status")),Reservation.valueOf(r.getString("reservation")),Payment.valueOf(r.getString("payment")),Delivery.valueOf(r.getString("delivery")),r.getBoolean("cancellation_requested"),r.getBoolean("business_failure")),r.getLong("version"));
    @Transactional public Creation create(OrderRequest request,String key,UUID correlation) {
        OrderRequest.validateIdempotencyKey(key); UUID id=UUID.randomUUID();
        int inserted=db.update("insert into orders(id,owner,idempotency_key,fingerprint,sku,quantity,unit_price,correlation_id,status,reservation,payment,delivery,cancellation_requested,business_failure) values(?,?,?,?,?,?,?,?,?,?,?,?,false,false) on conflict(owner,idempotency_key) do nothing",id,request.owner(),key,request.fingerprint(),request.sku(),request.quantity(),request.unitPrice(),correlation,"CREATED","NONE","NONE","NONE");
        var row=db.queryForList("select id,fingerprint from orders where owner=? and idempotency_key=? for update",request.owner(),key).getFirst();
        if(!request.fingerprint().equals(row.get("fingerprint"))) throw new ResponseStatusException(HttpStatus.CONFLICT,"Idempotency key already used with another payload");
        Order o=locked((UUID)row.get("id"));
        if(inserted==0) return new Creation(o,false);
        Message root=Message.root(o.id,o.correlationId,o.sku,o.quantity,o.total());
        // CREATED is committed and returned before the asynchronous reservation step.
        db.update("update orders set version=1 where id=?",o.id);
        db.update("insert into order_history(order_id,event_id,event_type,status,version) values(?,?,?,?,?)",
                o.id,root.next("ORDER_CREATED").id(),"ORDER_CREATED","CREATED",1L);
        messages.event(root.next("ORDER_STATUS_CREATED"));
        messages.lifecycle(root);
        return new Creation(new Order(o.id,o.owner,o.sku,o.quantity,o.unitPrice,o.correlationId,o.state,1L),true);
    }
    @Transactional(readOnly=true) public Order get(UUID id,String owner){return db.query("select * from orders where id=? and owner=?",MAPPER,id,owner).stream().findFirst().orElseThrow(OrderService::missing);}
    @Transactional(readOnly=true) public List<Order> list(String owner,int limit,int offset){
        if(limit<1||limit>100||offset<0) throw new IllegalArgumentException("Invalid pagination");
        return db.query("select * from orders where owner=? order by created_at desc,id limit ? offset ?",MAPPER,owner,limit,offset);
    }
    @Transactional(readOnly=true) public List<java.util.Map<String,Object>> history(UUID id,String owner){get(id,owner);return db.queryForList("select event_type,status,version,created_at from order_history where order_id=? order by version",id);}
    @Transactional public Order cancel(UUID id,String owner){
        Order o=locked(id); if(!o.owner.equals(owner))throw missing();
        if(o.state.cancellationRequested() || o.state.status()==Status.CANCELLED) return o;
        Message m=Message.root(o.id,o.correlationId,o.sku,o.quantity,o.total()).next("CANCEL_REQUESTED");
        return transition(o,m,Event.CANCEL_REQUESTED);
    }
    @Transactional public void handle(Message m){
        Event event;
        try{event=Event.valueOf(m.type());}catch(IllegalArgumentException ex){return;}
        if(event==Event.CANCEL_REQUESTED)return;
        if(!messages.accept(m))return;
        Order o=locked(m.orderId());
        if(!o.correlationId.equals(m.correlationId())||!o.sku.equals(m.sku())||o.quantity!=m.quantity()||o.total()!=m.amount())throw new IllegalStateException("Event does not match order");
        if(event==Event.START){
            if(!m.id().equals(o.id))throw new IllegalStateException("Start identity mismatch");
            // Cancellation may commit before the queued start arrives.
            if(o.state.status()==Status.CANCELLED&&o.state.reservation()==Reservation.NONE)return;
        }
        if(event==Event.BEGIN_PAYMENT){
            var reservationEvent=db.queryForObject(
                    "select event_id from order_history where order_id=? and event_type='RESERVED'",
                    UUID.class,o.id);
            var expected=new Message(reservationEvent,o.id,o.correlationId,"RESERVED",
                    o.sku,o.quantity,o.total(),1).next("BEGIN_PAYMENT");
            if(!expected.id().equals(m.id()))throw new IllegalStateException("Payment trigger identity mismatch");
            // If cancellation won before payment began, the queued trigger is obsolete.
            if(o.state.cancellationRequested()&&o.state.payment()==Payment.NONE)return;
        }
        transition(o,m,event);
    }
    private Order locked(UUID id){return db.query("select * from orders where id=? for update",MAPPER,id).stream().findFirst().orElseThrow(OrderService::missing);}
    private Order transition(Order o,Message m,Event event){
        Transition t=OrderSaga.apply(o.state,event); State s=t.state(); long next=o.version+1;
        db.update("update orders set status=?,reservation=?,payment=?,delivery=?,cancellation_requested=?,business_failure=?,version=? where id=?",s.status().name(),s.reservation().name(),s.payment().name(),s.delivery().name(),s.cancellationRequested(),s.businessFailure(),next,o.id);
        db.update("insert into order_history(order_id,event_id,event_type,status,version) values(?,?,?,?,?)",o.id,m.id(),event.name(),s.status().name(),next);
        // Publish the committed lifecycle milestone before its causal next step.
        if(o.state.status()!=s.status())messages.event(m.next("ORDER_STATUS_"+s.status().name()));
        for(Command c:t.commands()){
            if(c==Command.BEGIN_PAYMENT)messages.lifecycle(m.next(c.name()));
            else messages.command(m.next(c.name()));
        }
        return new Order(o.id,o.owner,o.sku,o.quantity,o.unitPrice,o.correlationId,s,next);
    }
    private static ResponseStatusException missing(){return new ResponseStatusException(HttpStatus.NOT_FOUND,"Order not found");}
}
