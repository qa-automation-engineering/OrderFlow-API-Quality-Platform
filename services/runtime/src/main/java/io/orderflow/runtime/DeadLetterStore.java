package io.orderflow.runtime;

import io.orderflow.domain.Message;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.List;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.UUID;

/** Service-owned durable recovery ledger. Original broker coordinates deduplicate capture. */
@Repository
public class DeadLetterStore {
    private final JdbcTemplate db;
    private final EventCodec codec;
    private final String service;

    public DeadLetterStore(JdbcTemplate db, EventCodec codec,
                           @Value("${spring.application.name}") String service) {
        this.db = db;
        this.codec = codec;
        this.service = service;
    }

    public record Entry(long id, String payload, int attempts) {}

    @Transactional
    public void capture(ConsumerRecord<?, ?> record, Exception failure) {
        String payload = record.value() instanceof String value ? value : "";
        String key = record.key() instanceof String value ? value : "";
        Message message = null;
        try {
            message = codec.decode(payload);
        } catch (IllegalArgumentException ignored) {
            // Invalid envelopes are retained in quarantine and never replayed.
        }
        boolean recoverable = message != null &&
                RecoveryPolicy.accepts(service, record.topic(), key, message);
        UUID eventId = message == null ? null : message.id();
        UUID orderId = message == null ? null : message.orderId();
        String type = message == null ? "" : message.type();
        db.update("""
                insert into dead_letter_recovery
                    (source_topic,source_partition,source_offset,event_id,order_id,message_type,
                     payload,status,recoverable,next_attempt_at,last_failure)
                values (?,?,?,?,?,?,?,?,?,now()+interval '5 seconds',?)
                on conflict(source_topic,source_partition,source_offset) do nothing
                """, record.topic(), record.partition(), record.offset(), eventId, orderId,
                type, payload, recoverable ? "PENDING" : "QUARANTINED", recoverable,
                failureClass(failure));
    }

    @Transactional
    public Optional<Entry> claim() {
        db.update("""
                update dead_letter_recovery
                set status='QUARANTINED', updated_at=now(), last_failure='RecoveryLeaseExpired'
                where status='RUNNING' and next_attempt_at<=now() and attempts>=?
                """, RecoveryPolicy.MAX_ATTEMPTS);
        var entries = db.query("""
                update dead_letter_recovery
                set status='RUNNING', attempts=attempts+1,
                    next_attempt_at=now()+interval '60 seconds',updated_at=now()
                where id=(select id from dead_letter_recovery
                    where status in ('PENDING','RUNNING') and attempts<? and next_attempt_at<=now()
                    order by next_attempt_at,id limit 1 for update skip locked)
                returning id,payload,attempts
                """, (row, i) -> new Entry(row.getLong(1), row.getString(2), row.getInt(3)),
                RecoveryPolicy.MAX_ATTEMPTS);
        return entries.stream().findFirst();
    }

    /** Must be called inside the same transaction as the business handler and completion. */
    public boolean lock(Entry entry) {
        return !db.query("""
                select id from dead_letter_recovery
                where id=? and status='RUNNING' and attempts=? for update
                """, (row, i) -> row.getLong(1), entry.id(), entry.attempts()).isEmpty();
    }

    public void complete(Entry entry) {
        int changed = db.update("""
                update dead_letter_recovery set status='RECOVERED',updated_at=now()
                where id=? and status='RUNNING' and attempts=?
                """, entry.id(), entry.attempts());
        if (changed != 1) {
            throw new IllegalStateException("Recovery claim changed before completion");
        }
    }

    @Transactional
    public void failed(Entry entry, RuntimeException failure) {
        db.update("""
                update dead_letter_recovery
                set status=?,next_attempt_at=now()+(? * interval '1 second'),
                    last_failure=?,updated_at=now()
                where id=? and status='RUNNING' and attempts=?
                """, entry.attempts() >= RecoveryPolicy.MAX_ATTEMPTS ? "QUARANTINED" : "PENDING",
                RecoveryPolicy.backoffSeconds(entry.attempts()), failureClass(failure),
                entry.id(), entry.attempts());
    }

    public record View(long id, UUID eventId, UUID orderId, String messageType, String status,
                       int attempts, int manualRequeues, boolean recoverable, String lastFailure) {}

    private static final org.springframework.jdbc.core.RowMapper<View> VIEW = (row, i) ->
            new View(row.getLong("id"), row.getObject("event_id", UUID.class),
                    row.getObject("order_id", UUID.class), row.getString("message_type"),
                    row.getString("status"), row.getInt("attempts"), row.getInt("manual_requeues"),
                    row.getBoolean("recoverable"), row.getString("last_failure"));

    @Transactional(readOnly = true)
    public List<View> list(UUID orderId, QueryPage page) {
        return db.query("""
                select id,event_id,order_id,message_type,status,attempts,manual_requeues,recoverable,last_failure
                from dead_letter_recovery where order_id=? order by id limit ? offset ?
                """, VIEW, orderId, page.limit(), page.offset());
    }

    @Transactional
    public View requeue(long id) {
        if (id <= 0) {
            throw new IllegalArgumentException("Invalid recovery identifier");
        }
        var rows = db.query("""
                select id,event_id,order_id,message_type,status,attempts,manual_requeues,recoverable,last_failure
                from dead_letter_recovery where id=? for update
                """, VIEW, id);
        View existing = rows.stream().findFirst().orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Recovery record not found"));
        if (!"QUARANTINED".equals(existing.status()) || !existing.recoverable()
                || existing.manualRequeues() >= 3) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Recovery record is not eligible for retry");
        }
        db.update("""
                update dead_letter_recovery set status='PENDING',attempts=0,
                    manual_requeues=manual_requeues+1,next_attempt_at=now(),
                    last_failure='OperatorRequested',updated_at=now()
                where id=?
                """, id);
        return new View(existing.id(), existing.eventId(), existing.orderId(), existing.messageType(),
                "PENDING", 0, existing.manualRequeues()+1, true, "OperatorRequested");
    }

    private static String failureClass(Throwable failure) {
        String name = failure.getClass().getName();
        return name.length() <= 180 ? name : name.substring(0, 180);
    }
}
