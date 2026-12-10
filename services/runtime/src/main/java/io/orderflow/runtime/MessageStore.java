package io.orderflow.runtime;
import io.orderflow.domain.Message;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.scheduling.annotation.Scheduled;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import io.micrometer.core.instrument.MeterRegistry;

@Repository
public class MessageStore {
    public static final String COMMANDS = "orderflow.commands.v1";
    public static final String EVENTS = "orderflow.events.v1";
    public static final String LIFECYCLE = "orderflow.lifecycle.v1";
    private final JdbcTemplate db; private final EventCodec codec; private final KafkaTemplate<String,String> kafka; private final MeterRegistry metrics;
    private static final Logger LOG=LoggerFactory.getLogger(MessageStore.class);
    public MessageStore(JdbcTemplate db, EventCodec codec, KafkaTemplate<String,String> kafka, MeterRegistry metrics) { this.db=db; this.codec=codec; this.kafka=kafka; this.metrics=metrics; }
    private static void requireTransaction() { if (!TransactionSynchronizationManager.isActualTransactionActive()) throw new IllegalStateException("Message operation outside business transaction"); }
    public boolean accept(Message m) {
        requireTransaction();
        return db.update("insert into inbox(event_id) values (?) on conflict do nothing", m.id()) == 1;
    }
    public void command(Message m) { enqueue(COMMANDS,m); }
    public void event(Message m) { enqueue(EVENTS,m); }
    public void lifecycle(Message m) { enqueue(LIFECYCLE,m); }
    private void enqueue(String topic, Message m) {
        requireTransaction();
        // A collision is a defect, not silently discarded. Inbox filters transport duplicates.
        db.update("insert into outbox(event_id, topic, aggregate_id, payload) values (?,?,?,?)",m.id(),topic,m.orderId(),codec.encode(m));
    }
    private record Pending(long sequence, String topic, UUID key, String payload) {}
    @Scheduled(fixedDelayString="${orderflow.outbox.delay-ms:250}")
    @Transactional
    public void relay() {
        // A transaction-scoped advisory lock serializes publishers for this database.
        // Ack before marking: crash after ack can redeliver; consumer inbox is mandatory.
        boolean lock = Boolean.TRUE.equals(db.queryForObject("select pg_try_advisory_xact_lock(61512031)",Boolean.class));
        if(!lock) return;
        var pending=db.query("select sequence,topic,aggregate_id,payload from outbox where published_at is null order by sequence limit 30 for update", (rs,i)->new Pending(rs.getLong(1),rs.getString(2),rs.getObject(3,UUID.class),rs.getString(4)));
        for(Pending p:pending) {
            try {
                kafka.send(p.topic,p.key.toString(),p.payload).get(18,TimeUnit.SECONDS);
                db.update("update outbox set published_at=now() where sequence=?",p.sequence);
                metrics.counter("orderflow.outbox.published").increment();
            } catch(InterruptedException ex) { Thread.currentThread().interrupt(); throw new IllegalStateException("Outbox relay interrupted",ex); }
            catch(Exception ex) { metrics.counter("orderflow.outbox.failure").increment(); LOG.warn("Outbox relay failed at sequence {}",p.sequence,ex); throw new IllegalStateException("Outbox relay failed",ex); }
        }
    }
}
