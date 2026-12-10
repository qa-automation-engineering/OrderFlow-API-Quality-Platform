package io.orderflow.runtime;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.util.backoff.FixedBackOff;
import org.apache.kafka.common.TopicPartition;
@Configuration
public class KafkaConfiguration {
    @Bean DefaultErrorHandler errorHandler(KafkaTemplate<String,String> kafka) {
        var recoverer = new DeadLetterPublishingRecoverer(kafka,(record, ex)->new TopicPartition(record.topic()+".DLT",record.partition()));
        recoverer.setFailIfSendResultIsError(true);
        return new DefaultErrorHandler(recoverer,new FixedBackOff(1000L,3L));
    }
}
