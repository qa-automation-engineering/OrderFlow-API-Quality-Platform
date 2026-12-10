package io.orderflow.automation;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.orderflow.domain.Message;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import java.util.*;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Supplier;
import io.qameta.allure.Allure;

/** Read-only observation of the owned local Kafka broker. Does not publish messages. */
public final class KafkaEventValidator {
    private static final String TOPIC="orderflow.events.v1";
    public record Observed(Message message,int partition,long offset){}
    private final ObjectMapper mapper=new ObjectMapper();
    private final Supplier<Consumer<String,String>> consumerFactory;
    public KafkaEventValidator(){this(KafkaEventValidator::localConsumer);}
    KafkaEventValidator(Supplier<Consumer<String,String>> consumerFactory){this.consumerFactory=consumerFactory;}

    private static Consumer<String,String> localConsumer(){
        Properties props=new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,"127.0.0.1:19092");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG,StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG,StringDeserializer.class.getName());
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG,"false");
        props.put(ConsumerConfig.GROUP_ID_CONFIG,"qa-observer-"+UUID.randomUUID());
        props.put(ConsumerConfig.DEFAULT_API_TIMEOUT_MS_CONFIG,"8000");
        props.put(ConsumerConfig.REQUEST_TIMEOUT_MS_CONFIG,"5000");
        return new KafkaConsumer<>(props);
    }

    public List<Observed> await(UUID orderId,UUID correlation,Set<String> expected,Duration limit){
        return awaitTopic(TOPIC,orderId,correlation,expected,limit);
    }
    public enum DeadLetterSource { COMMANDS, EVENTS, LIFECYCLE }
    /** Observe only the three fixed local dead-letter topics. */
    public List<Observed> awaitDeadLetter(DeadLetterSource source,UUID orderId,UUID correlation,Set<String> expected,Duration limit){
        Objects.requireNonNull(source);
        String topic=switch(source){
            case COMMANDS -> "orderflow.commands.v1.DLT";
            case EVENTS -> "orderflow.events.v1.DLT";
            case LIFECYCLE -> "orderflow.lifecycle.v1.DLT";
        };
        return awaitTopic(topic,orderId,correlation,expected,limit);
    }
    private List<Observed> awaitTopic(String topic,UUID orderId,UUID correlation,Set<String> expected,Duration limit){
        if(expected.isEmpty()||limit.isNegative()||limit.isZero())throw new IllegalArgumentException("Expected events and a positive deadline required");
        List<Observed> observed=new ArrayList<>();Set<String> found=new HashSet<>();Instant deadline=Instant.now().plus(limit);
        try(var consumer=consumerFactory.get()){
            var partitions=consumer.partitionsFor(topic,Duration.ofSeconds(8)).stream().map(p->new TopicPartition(topic,p.partition())).toList();
            if(partitions.isEmpty())throw new AssertionError("Event topic is absent");
            consumer.assign(partitions);consumer.seekToBeginning(partitions);
            while(Instant.now().isBefore(deadline)){
                for(var record:consumer.poll(Duration.ofMillis(300))){
                    if(!orderId.toString().equals(record.key()))continue;
                    Message m;try{m=mapper.readValue(record.value(),Message.class);}catch(Exception ex){throw new AssertionError("Invalid envelope for order",ex);}
                    if(!m.orderId().equals(orderId)||!m.correlationId().equals(correlation))throw new AssertionError("Correlation or aggregate key mismatch");
                    observed.add(new Observed(m,record.partition(),record.offset()));found.add(m.type());
                }
                if(found.containsAll(expected))break;
            }
        }finally{Allure.addAttachment("Observed Kafka events","text/plain",observed.toString(),".txt");}
        if(!found.containsAll(expected))throw new AssertionError("Missing events: "+expected.stream().filter(e->!found.contains(e)).toList());
        if(observed.stream().map(Observed::partition).distinct().count()!=1)throw new AssertionError("One aggregate must use one partition within a topic");
        return List.copyOf(observed);
    }

    public void assertBefore(List<Observed> events,String earlier,String later){
        if(events.stream().map(Observed::partition).distinct().count()!=1)
            throw new AssertionError("Cannot compare offsets from different partitions");
        long a=events.stream().filter(x->x.message.type().equals(earlier)).mapToLong(Observed::offset).min().orElseThrow();
        long b=events.stream().filter(x->x.message.type().equals(later)).mapToLong(Observed::offset).min().orElseThrow();
        if(a>=b)throw new AssertionError(earlier+" must precede "+later);
    }
}
