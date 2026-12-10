package io.orderflow.inventory;
import org.springframework.stereotype.Component;
import org.springframework.kafka.annotation.KafkaListener;
import io.orderflow.runtime.EventCodec;
import io.orderflow.runtime.MessageStore;
import org.slf4j.MDC;
@Component
public class Consumer {
    private final EventCodec codec; private final InventoryService service;
    public Consumer(EventCodec codec,InventoryService service){this.codec=codec;this.service=service;}
    @KafkaListener(topics=MessageStore.COMMANDS) public void receive(String payload){
        var message=codec.decode(payload);
        try(MDC.MDCCloseable ignored=MDC.putCloseable("correlationId",message.correlationId().toString())){service.handle(message);}
    }
}
