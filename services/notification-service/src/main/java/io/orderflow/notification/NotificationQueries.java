package io.orderflow.notification;

import io.orderflow.domain.OrderSaga.Status;
import io.orderflow.runtime.QueryPage;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly=true)
public class NotificationQueries {
    private final JdbcTemplate db;
    public NotificationQueries(JdbcTemplate db){this.db=db;}
    public List<Map<String,Object>> search(String type,QueryPage page){
        if(type==null||!type.startsWith("ORDER_STATUS_"))throw new IllegalArgumentException("Unknown notification type");
        Status.valueOf(type.substring("ORDER_STATUS_".length()));
        return db.queryForList("select event_id,order_id,correlation_id,event_type,created_at from notifications where event_type=? order by created_at desc,event_id limit ? offset ?",type,page.limit(),page.offset());
    }
    public List<Map<String,Object>> summary(){
        return db.queryForList("select event_type,count(*) as count from notifications group by event_type order by event_type");
    }
}
