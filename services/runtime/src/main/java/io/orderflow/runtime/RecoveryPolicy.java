package io.orderflow.runtime;

import io.orderflow.domain.Message;
import io.orderflow.domain.OrderSaga;
import java.util.Set;

/** Recovery is bounded and restricted to supported local business envelopes. */
final class RecoveryPolicy {
    static final int MAX_ATTEMPTS = 5;

    private RecoveryPolicy() {}

    static boolean accepts(String service, String topic, String key, Message message) {
        if (key == null || !key.equals(message.orderId().toString())
                || message.quantity() > 1000 || message.amount() > 100_000_000_000L
                || message.sku().isBlank() || message.sku().length() > 64) {
            return false;
        }
        String type = message.type();
        if (MessageStore.LIFECYCLE.equals(topic)) {
            return "order-service".equals(service) && Set.of("START", "BEGIN_PAYMENT").contains(type);
        }
        if (MessageStore.COMMANDS.equals(topic)) {
            return switch (service) {
                case "inventory-service" -> Set.of("RESERVE", "RELEASE_RESERVATION",
                        "COMMIT_RESERVATION").contains(type);
                case "payment-service" -> Set.of("CAPTURE", "RECONCILE", "REFUND").contains(type);
                case "delivery-service" -> Set.of("CREATE_DELIVERY", "CANCEL_DELIVERY").contains(type);
                default -> false;
            };
        }
        if (!MessageStore.EVENTS.equals(topic)) {
            return false;
        }
        if ("order-service".equals(service)) {
            try {
                var event = OrderSaga.Event.valueOf(type);
                return event != OrderSaga.Event.CANCEL_REQUESTED && event != OrderSaga.Event.START
                        && event != OrderSaga.Event.BEGIN_PAYMENT;
            } catch (IllegalArgumentException ex) {
                return false;
            }
        }
        if ("notification-service".equals(service) && type.startsWith("ORDER_STATUS_")) {
            try {
                OrderSaga.Status.valueOf(type.substring("ORDER_STATUS_".length()));
                return true;
            } catch (IllegalArgumentException ex) {
                return false;
            }
        }
        return false;
    }

    static int backoffSeconds(int attempt) {
        if (attempt < 1 || attempt > MAX_ATTEMPTS) {
            throw new IllegalArgumentException("Invalid recovery attempt");
        }
        return Math.min(30, 1 << attempt);
    }
}
