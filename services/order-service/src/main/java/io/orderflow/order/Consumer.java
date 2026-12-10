package io.orderflow.order;

import org.springframework.stereotype.Component;
import org.springframework.kafka.annotation.KafkaListener;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import io.orderflow.runtime.EventCodec;
import io.orderflow.runtime.MessageStore;
import io.orderflow.runtime.RecoveryHandler;
import io.orderflow.domain.Message;
import org.slf4j.MDC;

@Component
public class Consumer implements RecoveryHandler {
    private final EventCodec codec;
    private final OrderService service;

    public Consumer(EventCodec codec, OrderService service) {
        this.codec = codec;
        this.service = service;
    }

    @KafkaListener(topics = {MessageStore.EVENTS, MessageStore.LIFECYCLE})
    public void receive(ConsumerRecord<String,String> record) {
        var message = codec.decode(record.value());
        boolean internal = "START".equals(message.type()) || "BEGIN_PAYMENT".equals(message.type());
        if (internal != MessageStore.LIFECYCLE.equals(record.topic())) {
            throw new IllegalArgumentException("Lifecycle topic mismatch");
        }
        handle(message);
    }

    @Override public void replay(String payload) {
        // The recovery ledger has already checked the original topic and message identity.
        handle(codec.decode(payload));
    }

    private void handle(Message message) {
        try (MDC.MDCCloseable ignored = MDC.putCloseable("correlationId", message.correlationId().toString())) {
            service.handle(message);
        }
    }
}
