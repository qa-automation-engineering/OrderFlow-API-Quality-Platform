package io.orderflow.runtime;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.orderflow.domain.Message;
import org.springframework.stereotype.Component;
@Component
public class EventCodec {
    private final ObjectMapper mapper = new ObjectMapper();
    public String encode(Message m) { try { return mapper.writeValueAsString(m); } catch (Exception ex) { throw new IllegalArgumentException("Cannot encode message", ex); } }
    public Message decode(String payload) { try { return mapper.readValue(payload, Message.class); } catch (Exception ex) { throw new IllegalArgumentException("Invalid message envelope", ex); } }
}
