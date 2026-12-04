package com.iot.gatewaymock.uplink;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import com.iot.gatewaymock.codec.GatewayFrameCodec;
import com.iot.gatewaymock.codec.ProtocolCodec;
import com.iot.gatewaymock.config.GatewayConfig;
import com.iot.gatewaymock.model.TransportMessage;
import com.iot.gatewaymock.net.GatewayConnection;

public class UplinkScheduleTest {

    @Test
    public void usesHeartbeatThreeMinutesAndSensorFiveMinutesByDefault() {
        GatewayConfig config = new GatewayConfig();
        assertEquals(180_000, config.getHeartbeatIntervalMs());
        assertEquals(300_000, config.getSensorIntervalMs());
    }

    @Test
    public void parsesDedicatedIntervals() {
        GatewayConfig config = GatewayConfig.parse(new String[] {
                "--token=MASTER0001",
                "--heartbeat-interval=120000",
                "--sensor-interval=240000"
        });
        assertEquals(120_000, config.getHeartbeatIntervalMs());
        assertEquals(240_000, config.getSensorIntervalMs());
    }

    @Test
    @SuppressWarnings("deprecation")
    public void legacyIntervalSetsBothPeriods() {
        GatewayConfig config = GatewayConfig.parse(new String[] {
                "--token=MASTER0001",
                "--interval=90000"
        });
        assertEquals(90_000, config.getHeartbeatIntervalMs());
        assertEquals(90_000, config.getSensorIntervalMs());
        assertEquals(90_000, config.getReportIntervalMs());
    }

    @Test
    public void onlyHeartbeatAndSensorDataAreScheduled() {
        assertEquals(Arrays.asList(0x01, 0x18), PeriodicUplinkReporter.scheduledServiceTypes());
    }

    @Test
    public void scheduledIdsAreRandomizedAndPositive() {
        PeriodicUplinkReporter reporter =
                new PeriodicUplinkReporter(new GatewayConfig(), null, null, null, null, null);

        int firstMessageId = reporter.nextMessageId();
        int secondMessageId = reporter.nextMessageId();
        int firstEventId = reporter.nextEventId();

        assertTrue(firstMessageId > 0);
        assertTrue(secondMessageId > 0);
        assertTrue(firstEventId > 0);
        assertNotEquals(firstMessageId, secondMessageId);
    }

    @Test
    public void resendsKeepEventIdAndRefreshMessageId() throws Exception {
        GatewayConfig config = new GatewayConfig();
        ProtocolCodec codec = new ProtocolCodec();
        int serviceType = PeriodicUplinkReporter.SENSOR_DATA_SERVICE_TYPE;
        byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), serviceType,
                codec.encode(serviceType, codec.sample(serviceType)), 700, 900, new byte[10]);
        UplinkResendQueue queue = new UplinkResendQueue(config);
        queue.track(900, 700, serviceType, payload, 0L);
        RecordingConnection connection = new RecordingConnection();
        PeriodicUplinkReporter reporter = new PeriodicUplinkReporter(config, codec, connection,
                () -> new byte[10], queue, () -> true);

        reporter.resendDue(60_000L);
        reporter.resendDue(120_000L);

        assertEquals(2, connection.sent.size());
        TransportMessage first = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        TransportMessage second = GatewayFrameCodec.decodePayload(connection.sent.get(1), codec);
        assertEquals(serviceType, first.getServiceType());
        assertEquals(700, first.getEventId());
        assertEquals(700, second.getEventId());
        assertNotEquals(900, first.getMessageId());
        assertNotEquals(first.getMessageId(), second.getMessageId());
        queue.ack(second.getMessageId());
        assertEquals(0, queue.size(), "ACK of the latest messageId must clear the pending entry");
    }

    @Test
    public void timeSyncRequestIsEmptyUplinkNotTrackedForResend() throws Exception {
        GatewayConfig config = new GatewayConfig();
        ProtocolCodec codec = new ProtocolCodec();
        UplinkResendQueue queue = new UplinkResendQueue(config);
        RecordingConnection connection = new RecordingConnection();
        PeriodicUplinkReporter reporter = new PeriodicUplinkReporter(config, codec, connection,
                () -> new byte[10], queue, () -> true);

        reporter.sendTimeSyncRequest();

        assertEquals(1, connection.sent.size());
        TransportMessage message = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(PeriodicUplinkReporter.TIME_SYNC_REQUEST_SERVICE_TYPE, message.getServiceType());
        assertEquals(4, message.getServiceType());
        assertEquals(0, message.getServiceData().length, "0x04 is an empty-payload uplink");
        assertTrue(message.getEventId() > 0);
        assertTrue(message.getMessageId() > 0);
        assertEquals(0, queue.size(), "0x04 follows heartbeat policy: no resend tracking");
    }

    private static final class RecordingConnection implements GatewayConnection {
        final List<byte[]> sent = new ArrayList<>();

        @Override public void connect() { }
        @Override public boolean isConnected() { return true; }
        @Override public void send(byte[] payload) { sent.add(payload.clone()); }
        @Override public void addListener(Consumer<TransportMessage> listener) { }
        @Override public void removeListener(Consumer<TransportMessage> listener) { }
        @Override public void setLinkListener(Runnable onBroken) { }
        @Override public void close() { }
    }
}
