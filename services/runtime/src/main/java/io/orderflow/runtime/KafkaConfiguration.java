package io.orderflow.runtime;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ConsumerAwareRecordRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.util.backoff.FixedBackOff;
import org.apache.kafka.common.TopicPartition;

@Configuration
public class KafkaConfiguration {
    @Bean
    DefaultErrorHandler errorHandler(KafkaTemplate<String,String> kafka, DeadLetterStore store) {
        var publisher = new DeadLetterPublishingRecoverer(kafka,
                (record, ex) -> new TopicPartition(record.topic() + ".DLT", record.partition()));
        publisher.setFailIfSendResultIsError(true);
        ConsumerAwareRecordRecoverer durable = (record, consumer, ex) -> {
            // Commit the recovery intent before acknowledging the original record.
            store.capture(record, ex);
            publisher.accept(record, consumer, ex);
        };
        return new DefaultErrorHandler(durable, new FixedBackOff(1000L, 3L));
    }
}
