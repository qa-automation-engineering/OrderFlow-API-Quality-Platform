package io.orderflow.payment;
import io.orderflow.domain.Payment;
import io.orderflow.domain.Message;
import io.orderflow.runtime.MessageStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.UUID;
import java.util.Set;
@Service
public class PaymentService {
    public record View(UUID orderId,long requested,long captured,long refunded,String status){}
    private final JdbcTemplate db;private final MessageStore messages;private final SyntheticProvider provider;
    public PaymentService(JdbcTemplate db,MessageStore messages,SyntheticProvider provider){this.db=db;this.messages=messages;this.provider=provider;}
    @Transactional public void handle(Message m){
        if(!Set.of("CAPTURE","RECONCILE","REFUND").contains(m.type())||!messages.accept(m))return;
        if(m.type().equals("CAPTURE")){
            if(db.update("insert into payments(order_id,requested,captured,refunded,status) values(?,?,0,0,'PENDING') on conflict do nothing",m.orderId(),m.amount())!=1)throw new IllegalStateException("Duplicate logical capture command");
        }
        Payment.Ledger l=db.query("select requested,captured,refunded,status from payments where order_id=? for update",(r,i)->new Payment.Ledger(r.getLong(1),r.getLong(2),r.getLong(3),Payment.Status.valueOf(r.getString(4))),m.orderId()).stream().findFirst().orElseThrow(()->new IllegalStateException("Payment missing"));
        if(l.requested()!=m.amount())throw new IllegalStateException("Payment amount mismatch");
        String event;
        if(m.type().equals("REFUND")){l=Payment.refund(l,l.net());event="PAYMENT_REFUNDED";}
        else{
            var outcome=m.type().equals("CAPTURE")?provider.capture(m.orderId(),m.amount()):provider.reconcile(m.orderId(),m.amount());
            if(outcome==SyntheticProvider.Result.UNCERTAIN){
                if(m.type().equals("RECONCILE"))throw new IllegalStateException("Reconciliation unresolved; retain uncertain status and retry through broker policy");
                l=Payment.uncertain(l);event="PAYMENT_UNCERTAIN";
            }else{boolean approved=outcome==SyntheticProvider.Result.APPROVED;l=Payment.confirm(l,approved);event=approved?"PAYMENT_CAPTURED":"PAYMENT_DECLINED";}
        }
        db.update("update payments set captured=?,refunded=?,status=? where order_id=?",l.captured(),l.refunded(),l.status().name(),m.orderId());
        db.update("insert into payment_history(order_id,event_id,operation,status) values(?,?,?,?)",m.orderId(),m.id(),m.type(),l.status().name());
        messages.event(m.next(event));
    }
    public View get(UUID id){return db.query("select order_id,requested,captured,refunded,status from payments where order_id=?",(r,i)->new View(r.getObject(1,UUID.class),r.getLong(2),r.getLong(3),r.getLong(4),r.getString(5)),id).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Payment not found"));}
    public Object history(UUID id){get(id);return db.queryForList("select operation,status,created_at from payment_history where order_id=? order by id",id);}
}
