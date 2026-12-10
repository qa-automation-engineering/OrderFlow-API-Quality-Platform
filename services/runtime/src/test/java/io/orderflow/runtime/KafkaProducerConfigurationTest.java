package io.orderflow.runtime;

import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import org.yaml.snakeyaml.Yaml;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

/** Validate the actual application configuration with the managed Kafka client. */
public class KafkaProducerConfigurationTest {
    @DataProvider public Object[][] services() {
        return new Object[][]{{"order-service"}, {"inventory-service"}, {"payment-service"},
                {"delivery-service"}, {"notification-service"}};
    }

    private static Map<?, ?> section(Map<?, ?> root, String key) {
        Object value = root.get(key);
        if (!(value instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("Missing YAML section: " + key);
        }
        return map;
    }

    @Test(dataProvider = "services")
    public void producerConfigurationIsConstructible(String service) throws Exception {
        Path config = Path.of("..", service, "src", "main", "resources", "application.yml");
        try (var reader = Files.newBufferedReader(config)) {
            Map<?, ?> doc = new Yaml().load(reader);
            Map<?, ?> producer = section(section(section(doc, "spring"), "kafka"), "producer");
            Map<String, Object> properties = new HashMap<>();
            section(producer, "properties").forEach((key, value) -> properties.put(key.toString(), value));
            properties.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, "127.0.0.1:19092");
            properties.put(ProducerConfig.ACKS_CONFIG, producer.get("acks").toString());
            properties.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
            properties.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
            var parsed = new ProducerConfig(properties);
            assertTrue(parsed.getInt(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG)
                    >= parsed.getInt(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG)
                    + parsed.getLong(ProducerConfig.LINGER_MS_CONFIG));
            assertTrue(parsed.getInt(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG) < 18000,
                    "Producer delivery timeout must fit the outbox acknowledgment deadline");
            assertEquals(parsed.getBoolean(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG), Boolean.TRUE);
            // The constructor performs the client's cross-field validation. No message is sent.
            try (var client = new KafkaProducer<String, String>(properties)) {
                client.close(Duration.ZERO);
            }
        }
    }
}
