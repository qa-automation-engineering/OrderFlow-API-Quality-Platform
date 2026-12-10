package io.orderflow.automation;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.orderflow.domain.Message;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.*;
import org.testng.annotations.Test;
import java.time.Duration;
import java.util.*;
import static org.testng.Assert.*;

public class KafkaEventValidatorUnitTest {
    private static final String TOPIC="orderflow.events.v1";
    private final ObjectMapper mapper=new ObjectMapper();
    private final UUID order=UUID.randomUUID(),correlation=UUID.randomUUID();
    private final Message root=Message.root(order,correlation,"SKU-1",1,100);
    private MockConsumer<String,String> consumer(int count,ConsumerRecord<String,String>... records){
        var c=new MockConsumer<String,String>("earliest");
        List<PartitionInfo> info=new ArrayList<>();Map<TopicPartition,Long> offsets=new HashMap<>();
        for(int i=0;i<count;i++){info.add(new PartitionInfo(TOPIC,i,Node.noNode(),new Node[0],new Node[0]));offsets.put(new TopicPartition(TOPIC,i),0L);}
        c.updatePartitions(TOPIC,info);c.updateBeginningOffsets(offsets);
        c.schedulePollTask(()->{for(var r:records)c.addRecord(r);});return c;
    }
    private ConsumerRecord<String,String> record(int partition,long offset,Message message)throws Exception{
        return new ConsumerRecord<>(TOPIC,partition,offset,message.orderId().toString(),mapper.writeValueAsString(message));
    }
    @Test public void validatesSequenceAndIgnoresUnrelatedOrders()throws Exception{
        var unrelated=Message.root(UUID.randomUUID(),correlation,"SKU-1",1,100).next("RESERVED");
        var c=consumer(2,record(0,0,unrelated),record(1,0,root.next("RESERVED")),record(1,1,root.next("PAYMENT_CAPTURED")));
        var validator=new KafkaEventValidator(()->c);var events=validator.await(order,correlation,Set.of("RESERVED","PAYMENT_CAPTURED"),Duration.ofSeconds(2));
        assertEquals(events.size(),2);validator.assertBefore(events,"RESERVED","PAYMENT_CAPTURED");
        expectThrows(AssertionError.class,()->validator.assertBefore(events,"PAYMENT_CAPTURED","RESERVED"));
    }
    @Test public void rejectsMissingTopic(){var validator=new KafkaEventValidator(()->consumer(0));expectThrows(AssertionError.class,()->validator.await(order,correlation,Set.of("RESERVED"),Duration.ofSeconds(1)));}
    @Test public void rejectsMalformedEnvelope(){
        var c=consumer(1,new ConsumerRecord<>(TOPIC,0,0,order.toString(),"not-json"));
        expectThrows(AssertionError.class,()->new KafkaEventValidator(()->c).await(order,correlation,Set.of("RESERVED"),Duration.ofSeconds(1)));
    }
    @Test public void rejectsWrongCorrelation()throws Exception{
        var wrong=Message.root(order,UUID.randomUUID(),"SKU-1",1,100).next("RESERVED");var c=consumer(1,record(0,0,wrong));
        expectThrows(AssertionError.class,()->new KafkaEventValidator(()->c).await(order,correlation,Set.of("RESERVED"),Duration.ofSeconds(1)));
    }
    @Test public void rejectsWrongAggregate()throws Exception{
        var wrong=Message.root(UUID.randomUUID(),correlation,"SKU-1",1,100).next("RESERVED");
        var c=consumer(1,new ConsumerRecord<>(TOPIC,0,0,order.toString(),mapper.writeValueAsString(wrong)));
        expectThrows(AssertionError.class,()->new KafkaEventValidator(()->c).await(order,correlation,Set.of("RESERVED"),Duration.ofSeconds(1)));
    }
    @Test public void rejectsMissingEvent(){var c=consumer(1);expectThrows(AssertionError.class,()->new KafkaEventValidator(()->c).await(order,correlation,Set.of("RESERVED"),Duration.ofMillis(100)));}
    @Test public void rejectsCrossPartitionSequence()throws Exception{
        var c=consumer(2,record(0,0,root.next("RESERVED")),record(1,0,root.next("PAYMENT_CAPTURED")));
        expectThrows(AssertionError.class,()->new KafkaEventValidator(()->c).await(order,correlation,Set.of("RESERVED","PAYMENT_CAPTURED"),Duration.ofSeconds(1)));
        var events=List.of(new KafkaEventValidator.Observed(root.next("RESERVED"),0,0),new KafkaEventValidator.Observed(root.next("PAYMENT_CAPTURED"),1,1));
        expectThrows(AssertionError.class,()->new KafkaEventValidator().assertBefore(events,"RESERVED","PAYMENT_CAPTURED"));
    }
    @Test public void fixedDeadLetterTopicsUseOriginalEnvelope() throws Exception {
        for(var source:KafkaEventValidator.DeadLetterSource.values()){
            String topic="orderflow."+source.name().toLowerCase(Locale.ROOT)+".v1.DLT";
            var c=new MockConsumer<String,String>("earliest");
            var partition=new TopicPartition(topic,0);
            c.updatePartitions(topic,List.of(new PartitionInfo(topic,0,Node.noNode(),new Node[0],new Node[0])));
            c.updateBeginningOffsets(Map.of(partition,0L));
            var event=root.next("RECONCILE");
            String payload=mapper.writeValueAsString(event);
            c.schedulePollTask(()->c.addRecord(new ConsumerRecord<>(topic,0,0,order.toString(),payload)));
            var result=new KafkaEventValidator(()->c).awaitDeadLetter(source,order,correlation,Set.of("RECONCILE"),Duration.ofSeconds(2));
            assertEquals(result.getFirst().message(),event);
        }
    }
    @Test public void rejectsInvalidExpectation(){
        var validator=new KafkaEventValidator();expectThrows(IllegalArgumentException.class,()->validator.await(order,correlation,Set.of(),Duration.ofSeconds(1)));
        expectThrows(IllegalArgumentException.class,()->validator.await(order,correlation,Set.of("RESERVED"),Duration.ZERO));
        expectThrows(IllegalArgumentException.class,()->validator.await(order,correlation,Set.of("RESERVED"),Duration.ofSeconds(-1)));
    }
}
