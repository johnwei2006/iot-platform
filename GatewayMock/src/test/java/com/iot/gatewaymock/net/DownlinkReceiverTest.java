package com.iot.gatewaymock.net;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.iot.gatewaymock.codec.GatewayFrameCodec;
import com.iot.gatewaymock.codec.ProtocolCodec;
import com.iot.gatewaymock.config.GatewayConfig;
import com.iot.gatewaymock.model.TransportMessage;

public class DownlinkReceiverTest {

    private static final byte[] TOKEN = { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10 };

    @Test
    public void businessDownlinkGetsServiceAckWithCurrentToken() throws Exception {
        FakeConnection connection = new FakeConnection();
        DownlinkReceiver receiver = receiver(connection);
        ProtocolCodec codec = new ProtocolCodec();
        byte[] payload = GatewayFrameCodec.buildPayload("30261203001", 99,
                codec.encode(99, codec.sample(99)), 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(payload, codec));

        assertEquals(1, connection.sent.size());
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(0, ack.getServiceData().length);
        assertEquals(7, ack.getEventId());
        assertEquals(9, ack.getMessageId());
        assertNotEquals(ack.getMessageId(), ack.getEventId());
        assertArrayEquals(TOKEN, ack.getToken());
    }

    @Test
    public void plainAckNotifiesListenerWithoutReply() throws Exception {
        FakeConnection connection = new FakeConnection();
        RecordingListener listener = new RecordingListener();
        DownlinkReceiver receiver = receiver(connection);
        receiver.setAckListener(listener);
        ProtocolCodec codec = new ProtocolCodec();
        byte[] payload = GatewayFrameCodec.buildPayload("30261203001", 0,
                new byte[0], 1, 42, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(payload, codec));

        assertEquals(List.of(42), listener.acks);
        assertTrue(connection.sent.isEmpty(), "ACK must not be acknowledged again");
    }

    @Test
    public void nakTriggersReauthentication() throws Exception {
        FakeConnection connection = new FakeConnection();
        RecordingListener listener = new RecordingListener();
        DownlinkReceiver receiver = receiver(connection);
        receiver.setAckListener(listener);
        ProtocolCodec codec = new ProtocolCodec();
        byte[] payload = GatewayFrameCodec.buildPayload("30261203001", 0,
                new byte[] { 2 }, 1, 43, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(payload, codec));

        assertEquals(List.of(2), listener.naks);
        assertEquals(1, listener.authRequired);
    }

    @Test
    public void sameEventIdWithDifferentMessageIdIsProcessedOnceButStillAcked() throws Exception {
        FakeConnection connection = new FakeConnection();
        DownlinkReceiver receiver = receiver(connection);
        ProtocolCodec codec = new ProtocolCodec();
        byte[] first = GatewayFrameCodec.buildPayload("30261203001", 99,
                codec.encode(99, codec.sample(99)), 7, 9, TOKEN);
        byte[] retry = GatewayFrameCodec.buildPayload("30261203001", 99,
                codec.encode(99, codec.sample(99)), 7, 10, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(first, codec));
        receiver.accept(GatewayFrameCodec.decodePayload(retry, codec));

        assertEquals(1, receiver.getProcessedBusinessCount());
        assertEquals(2, connection.sent.size(), "transmission retry must still be ACKed");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(1), codec);
        assertEquals(7, ack.getEventId());
        assertEquals(10, ack.getMessageId());
    }

    @Test
    public void duplicateDownlinkIsStillAcknowledged() throws Exception {
        FakeConnection connection = new FakeConnection();
        DownlinkReceiver receiver = receiver(connection);
        ProtocolCodec codec = new ProtocolCodec();
        byte[] payload = GatewayFrameCodec.buildPayload("30261203001", 99,
                codec.encode(99, codec.sample(99)), 7, 9, TOKEN);
        TransportMessage message = GatewayFrameCodec.decodePayload(payload, codec);

        receiver.accept(message);
        receiver.accept(message);

        assertEquals(2, connection.sent.size(), "firmware re-ACKs duplicates");
    }

    private static DownlinkReceiver receiver(FakeConnection connection) {
        return new DownlinkReceiver(new GatewayConfig(), connection,
                new ProtocolCodec(), () -> TOKEN);
    }

    private static final class RecordingListener implements DownlinkReceiver.AckListener {
        final List<Integer> acks = new ArrayList<>();
        final List<Integer> naks = new ArrayList<>();
        int authRequired;

        @Override public void onAck(int messageId) { acks.add(messageId); }
        @Override public void onNak(int code) { naks.add(code); }
        @Override public void onAuthRequired() { authRequired++; }
    }
}
