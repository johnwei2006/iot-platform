package com.iot.gatewaymock.uplink;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.iot.gatewaymock.codec.GatewayFrameCodec;
import com.iot.gatewaymock.codec.ProtocolCodec;
import com.iot.gatewaymock.config.GatewayConfig;
import com.iot.gatewaymock.model.TransportMessage;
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

    @Test
    public void resendRefreshesMessageIdKeepsEventIdAndRekeysForAck() throws Exception {
        GatewayConfig config = config();
        config.setMaxResendCount(2);
        UplinkResendQueue queue = new UplinkResendQueue(config);
        ProtocolCodec codec = new ProtocolCodec();
        byte[] payload = GatewayFrameCodec.buildPayload("30261203001", 0x18,
                codec.encode(0x18, codec.sample(0x18)), 700, 900, new byte[4]);
        queue.track(900, 700, 0x18, payload, 1_000L);
        AtomicInteger ids = new AtomicInteger(1_000);

        List<PendingUplink> first = queue.due(1_000L + 60_000L, ids::getAndIncrement);
        TransportMessage firstSent = GatewayFrameCodec.decodePayload(first.get(0).getPayload(), codec);
        assertEquals(700, firstSent.getEventId());
        assertEquals(1_000, firstSent.getMessageId());
        assertEquals(1_000L, first.get(0).getFirstSentAtMs());
        assertEquals(1, first.get(0).getResendCount());

        List<PendingUplink> second = queue.due(1_000L + 120_000L, ids::getAndIncrement);
        TransportMessage secondSent = GatewayFrameCodec.decodePayload(second.get(0).getPayload(), codec);
        assertNotEquals(firstSent.getMessageId(), secondSent.getMessageId());
        assertEquals(700, secondSent.getEventId());
        assertEquals(2, second.get(0).getResendCount());
        assertEquals(1_000L, second.get(0).getFirstSentAtMs());

        queue.ack(secondSent.getMessageId());
        assertEquals(0, queue.size());
    }

    @Test
    public void ackOfAnySentMessageIdRemovesRekeyedPending() throws Exception {
        ProtocolCodec codec = new ProtocolCodec();
        for (int ackMessageId : new int[] { 900, 1_000, 1_001 }) {
            GatewayConfig config = config();
            config.setMaxResendCount(3);
            UplinkResendQueue queue = new UplinkResendQueue(config);
            byte[] payload = GatewayFrameCodec.buildPayload("30261203001", 0x18,
                    codec.encode(0x18, codec.sample(0x18)), 700, 900, new byte[4]);
            queue.track(900, 700, 0x18, payload, 1_000L);
            AtomicInteger ids = new AtomicInteger(1_000);

            queue.due(1_000L + 60_000L, ids::getAndIncrement);
            queue.due(1_000L + 120_000L, ids::getAndIncrement);
            assertEquals(1, queue.size());

            queue.ack(ackMessageId);

            assertEquals(0, queue.size(), "ACK of any sent messageId must clear the pending uplink");
            assertTrue(queue.due(1_000L + 180_000L, ids::getAndIncrement).isEmpty(),
                    "cleared uplink must not be reported again");
        }
    }

    private static GatewayConfig config() {
        GatewayConfig config = new GatewayConfig();
        config.setMaxResendCount(1);
        config.setResendIntervalMs(60_000);
        return config;
    }
}
