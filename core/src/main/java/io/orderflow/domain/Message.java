package io.orderflow.domain;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;

/** Versioned message envelope. Stable IDs make redelivery of the same event identifiable. */
public record Message(UUID id, UUID orderId, UUID correlationId, String type,
                      String sku, int quantity, long amount, int schemaVersion) {
    public Message {
        Objects.requireNonNull(id); Objects.requireNonNull(orderId); Objects.requireNonNull(correlationId);
        Objects.requireNonNull(type); Objects.requireNonNull(sku);
        if (schemaVersion != 1 || type.isBlank() || quantity <= 0 || amount <= 0) throw new IllegalArgumentException("Invalid event envelope");
    }
    public static Message root(UUID orderId, UUID correlationId, String sku, int quantity, long amount) {
        return new Message(orderId, orderId, correlationId, "START", sku, quantity, amount, 1);
    }
    public Message next(String nextType) {
        UUID child = UUID.nameUUIDFromBytes((id + ":" + nextType).getBytes(StandardCharsets.UTF_8));
        return new Message(child, orderId, correlationId, nextType, sku, quantity, amount, schemaVersion);
    }
}
