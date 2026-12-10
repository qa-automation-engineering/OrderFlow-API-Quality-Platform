package io.orderflow.delivery;

import io.orderflow.domain.Delivery;
import io.orderflow.runtime.QueryPage;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly=true)
public class DeliveryQueries {
    private final JdbcTemplate db;
    public DeliveryQueries(JdbcTemplate db){this.db=db;}
    public List<DeliveryService.View> queue(Delivery status,QueryPage page){
        return db.query("select order_id,correlation_id,sku,quantity,amount,status from deliveries where status=? order by order_id limit ? offset ?",
            (r,i)->new DeliveryService.View(r.getObject(1,UUID.class),r.getObject(2,UUID.class),r.getString(3),r.getInt(4),r.getLong(5),Delivery.valueOf(r.getString(6))),status.name(),page.limit(),page.offset());
    }
    public List<Map<String,Object>> summary(){
        return db.queryForList("select status,count(*) as count,coalesce(sum(quantity),0) as quantity,coalesce(sum(amount),0) as amount from deliveries group by status order by status");
    }
}
