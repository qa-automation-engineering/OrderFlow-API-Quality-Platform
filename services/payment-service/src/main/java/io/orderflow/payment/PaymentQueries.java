package io.orderflow.payment;

import io.orderflow.domain.Payment.Status;
import io.orderflow.runtime.QueryPage;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly=true)
public class PaymentQueries {
    private final JdbcTemplate db;
    private final PaymentService payments;
    public PaymentQueries(JdbcTemplate db,PaymentService payments){this.db=db;this.payments=payments;}
    public record Balance(UUID orderId,long requested,long netCaptured,long refundable,String status){}
    public Balance balance(UUID id){
        var p=payments.get(id);
        long net=Math.subtractExact(p.captured(),p.refunded());
        return new Balance(id,p.requested(),net,"CAPTURED".equals(p.status())?net:0,p.status());
    }
    public List<PaymentService.View> list(Status status,QueryPage page){
        return db.query("select order_id,requested,captured,refunded,status from payments where status=? order by order_id limit ? offset ?",
            (r,i)->new PaymentService.View(r.getObject(1,UUID.class),r.getLong(2),r.getLong(3),r.getLong(4),r.getString(5)),status.name(),page.limit(),page.offset());
    }
    public List<Map<String,Object>> summary(){
        return db.queryForList("select status,count(*) as count,coalesce(sum(requested),0) as requested,coalesce(sum(captured),0) as captured,coalesce(sum(refunded),0) as refunded from payments group by status order by status");
    }
}
