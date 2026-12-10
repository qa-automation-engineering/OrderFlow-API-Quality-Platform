package io.orderflow.notification;
import io.orderflow.domain.Message;
import io.orderflow.runtime.MessageStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;
@Service
public class NotificationService {
    private final JdbcTemplate db;private final MessageStore messages;private final NotificationProvider provider;
    public NotificationService(JdbcTemplate db,MessageStore messages,NotificationProvider provider){this.db=db;this.messages=messages;this.provider=provider;}
    @Transactional public void handle(Message m){
        if(!m.type().startsWith("ORDER_STATUS_")||!messages.accept(m))return;
        // Only a local synthetic acknowledgement is used. A failed delivery rolls back the inbox.
        provider.deliver(m);
        db.update("insert into notifications(event_id,order_id,correlation_id,event_type) values(?,?,?,?)",m.id(),m.orderId(),m.correlationId(),m.type());
    }
    public Object list(UUID id){return db.queryForList("select event_id,order_id,correlation_id,event_type,created_at from notifications where order_id=? order by created_at,event_id",id);}
}
