package io.orderflow.notification;
import org.springframework.stereotype.Component;
import org.springframework.kafka.annotation.KafkaListener;
import io.orderflow.runtime.EventCodec;
import io.orderflow.runtime.MessageStore;
import io.orderflow.runtime.RecoveryHandler;
import org.slf4j.MDC;
@Component
public class Consumer implements RecoveryHandler {
    @Override public void replay(String payload) { receive(payload); }
    private final EventCodec codec; private final NotificationService service;
    public Consumer(EventCodec codec,NotificationService service){this.codec=codec;this.service=service;}
    @KafkaListener(topics=MessageStore.EVENTS) public void receive(String payload){
        var message=codec.decode(payload);
        try(MDC.MDCCloseable ignored=MDC.putCloseable("correlationId",message.correlationId().toString())){service.handle(message);}
    }
}
