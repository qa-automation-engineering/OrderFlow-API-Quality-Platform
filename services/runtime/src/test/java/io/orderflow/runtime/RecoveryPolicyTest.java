package io.orderflow.runtime;

import io.orderflow.domain.Message;
import java.util.UUID;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import static org.testng.Assert.*;

public class RecoveryPolicyTest {
    private final UUID order = UUID.randomUUID();
    private final UUID correlation = UUID.randomUUID();

    private Message event(String type) {
        return Message.root(order, correlation, "SKU-1", 1, 100).next(type);
    }

    @DataProvider
    public Object[][] supported() {
        return new Object[][] {
                {"order-service", MessageStore.EVENTS, "PAYMENT_CAPTURED"},
                {"order-service", MessageStore.LIFECYCLE, "START"},
                {"order-service", MessageStore.LIFECYCLE, "BEGIN_PAYMENT"},
                {"inventory-service", MessageStore.COMMANDS, "RESERVE"},
                {"payment-service", MessageStore.COMMANDS, "RECONCILE"},
                {"delivery-service", MessageStore.COMMANDS, "CREATE_DELIVERY"},
                {"notification-service", MessageStore.EVENTS, "ORDER_STATUS_PAID"}
        };
    }

    @Test(dataProvider = "supported")
    public void onlyOwningServiceMayRecover(String service, String topic, String type) {
        assertTrue(RecoveryPolicy.accepts(service, topic, order.toString(), event(type)));
        assertFalse(RecoveryPolicy.accepts("unknown-service", topic, order.toString(), event(type)));
        assertFalse(RecoveryPolicy.accepts(service, topic + ".DLT", order.toString(), event(type)));
        assertFalse(RecoveryPolicy.accepts(service, topic, UUID.randomUUID().toString(), event(type)));
        assertFalse(RecoveryPolicy.accepts(service, topic, order.toString(), event("INVALID")));
    }

    @Test
    public void boundedRetrySchedule() {
        int[] expected = {2,4,8,16,30};
        assertEquals(RecoveryPolicy.MAX_ATTEMPTS, expected.length);
        for (int i = 0; i < expected.length; i++) {
            assertEquals(RecoveryPolicy.backoffSeconds(i+1), expected[i]);
        }
        expectThrows(IllegalArgumentException.class, () -> RecoveryPolicy.backoffSeconds(0));
        expectThrows(IllegalArgumentException.class, () -> RecoveryPolicy.backoffSeconds(6));
    }

    @Test
    public void outOfRangeEnvelopeNeverReplayed() {
        var huge = Message.root(order, correlation, "SKU-1", 1001, 100).next("RESERVE");
        assertFalse(RecoveryPolicy.accepts("inventory-service", MessageStore.COMMANDS,
                order.toString(), huge));
        assertFalse(RecoveryPolicy.accepts("payment-service", MessageStore.COMMANDS,
                null, event("CAPTURE")));
    }
}
