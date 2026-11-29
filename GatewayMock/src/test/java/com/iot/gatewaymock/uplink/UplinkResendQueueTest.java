package com.iot.gatewaymock.uplink;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.iot.gatewaymock.config.GatewayConfig;
import com.iot.gatewaymock.uplink.UplinkResendQueue.PendingUplink;

public class UplinkResendQueueTest {

    private static final byte[] PAYLOAD = new byte[] { 1, 2, 3 };

    @Test
    public void ackRemovesPendingMessage() {
        UplinkResendQueue queue = new UplinkResendQueue(config());
        queue.track(9, 101, PAYLOAD, 1_000L);
        assertEquals(1, queue.size());

        queue.ack(9);
        assertEquals(0, queue.size());
    }

    @Test
    public void resendRespectsIntervalAndCountLimit() {
        UplinkResendQueue queue = new UplinkResendQueue(config());
        queue.track(9, 101, PAYLOAD, 1_000L);

        assertTrue(queue.due(1_000L + 10_000L).isEmpty());
        List<PendingUplink> due = queue.due(1_000L + 60_000L);
        assertEquals(1, due.size());
        assertEquals(1, due.get(0).getResendCount());
        assertTrue(queue.due(1_000L + 120_000L).isEmpty(), "maxResend=1 stops further resends");
    }

    @Test
    public void expiredEntriesAreDropped() {
        GatewayConfig config = config();
        UplinkResendQueue queue = new UplinkResendQueue(config);
        queue.track(9, 101, PAYLOAD, 1_000L);
        assertEquals(0, queue.expire(1_000L + 9 * 60_000L));
        assertEquals(1, queue.expire(1_000L + 11 * 60_000L));
        assertEquals(0, queue.size());
    }

    @Test
    public void heartbeatAndAckAreNotTracked() {
        UplinkResendQueue queue = new UplinkResendQueue(config());
        queue.track(1, 0, PAYLOAD, 0L);
        queue.track(2, 1, PAYLOAD, 0L);
        queue.track(0, 101, PAYLOAD, 0L);
        assertEquals(0, queue.size());
    }

    @Test
    public void capacityIsBounded() {
        UplinkResendQueue queue = new UplinkResendQueue(config());
        for (int i = 1; i <= 513; i++) {
            queue.track(i, 101, PAYLOAD, 1_000L);
        }
        assertEquals(512, queue.size());
        assertEquals(0, queue.due(1_000L + 60_000L).stream()
                .filter(entry -> entry.getMessageId() == 1).count());
    }

    private static GatewayConfig config() {
        GatewayConfig config = new GatewayConfig();
        config.setMaxResendCount(1);
        config.setResendIntervalMs(60_000);
        return config;
    }
}
