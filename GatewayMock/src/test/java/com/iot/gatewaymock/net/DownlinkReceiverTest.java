package com.iot.gatewaymock.net;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.iot.gatewaymock.codec.GatewayFrameCodec;
import com.iot.gatewaymock.codec.ProtocolCodec;
import com.iot.gatewaymock.config.GatewayConfig;
import com.iot.gatewaymock.model.TransportMessage;
import com.iot.gatewaymock.uplink.UplinkResendQueue;

public class DownlinkReceiverTest {

    private static final byte[] TOKEN = { 1, 2, 3, 4 };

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

    @Test
    public void infoQueryGetsInfoReportWithSameEventIdAndNewMessageId() throws Exception {
        FakeConnection connection = new FakeConnection();
        GatewayConfig config = new GatewayConfig();
        UplinkResendQueue queue = new UplinkResendQueue(config);
        DownlinkReceiver receiver = new DownlinkReceiver(config, connection,
                new ProtocolCodec(), () -> TOKEN, queue);
        ProtocolCodec codec = new ProtocolCodec();
        byte[] query = GatewayFrameCodec.buildPayload("30261203001", 5,
                new byte[0], 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(query, codec));

        assertEquals(2, connection.sent.size(), "0x05 should produce ACK plus 0x06 report");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(7, ack.getEventId());
        assertEquals(9, ack.getMessageId());

        TransportMessage report = GatewayFrameCodec.decodePayload(connection.sent.get(1), codec);
        assertEquals(6, report.getServiceType());
        assertEquals(7, report.getEventId(), "report must echo the query eventId");
        assertTrue(report.getMessageId() > 0);
        assertNotEquals(9, report.getMessageId(), "report needs a new transport messageId");
        assertArrayEquals(TOKEN, report.getToken());
        assertEquals("30261203001",
                report.getBusiness().getBusiness().path("gatewayId").asText());
        assertEquals(1, queue.size(), "report should wait for ACK under its new messageId");
    }

    @Test
    public void configQueryGetsConfigReportWithSameEventIdAndNewMessageId() throws Exception {
        FakeConnection connection = new FakeConnection();
        GatewayConfig config = new GatewayConfig();
        UplinkResendQueue queue = new UplinkResendQueue(config);
        DownlinkReceiver receiver = new DownlinkReceiver(config, connection,
                new ProtocolCodec(), () -> TOKEN, queue);
        ProtocolCodec codec = new ProtocolCodec();
        byte[] query = GatewayFrameCodec.buildPayload("30261203001", 7,
                new byte[0], 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(query, codec));

        assertEquals(2, connection.sent.size(), "0x07 should produce ACK plus 0x08 report");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(7, ack.getEventId());
        assertEquals(9, ack.getMessageId());

        TransportMessage report = GatewayFrameCodec.decodePayload(connection.sent.get(1), codec);
        assertEquals(8, report.getServiceType());
        assertEquals(7, report.getEventId(), "report must echo the query eventId");
        assertTrue(report.getMessageId() > 0);
        assertNotEquals(9, report.getMessageId(), "report needs a new transport messageId");
        assertArrayEquals(TOKEN, report.getToken());
        assertEquals("30261203001",
                report.getBusiness().getBusiness().path("gatewayId").asText());
        assertEquals(1, queue.size(), "report should wait for ACK under its new messageId");
    }

    @Test
    public void configDownlinkGetsConfigResponseWithSameEventIdAndNewMessageId() throws Exception {
        FakeConnection connection = new FakeConnection();
        GatewayConfig config = new GatewayConfig();
        UplinkResendQueue queue = new UplinkResendQueue(config);
        DownlinkReceiver receiver = new DownlinkReceiver(config, connection,
                new ProtocolCodec(), () -> TOKEN, queue);
        ProtocolCodec codec = new ProtocolCodec();
        ObjectNode configFields = codec.sample(9).deepCopy();
        configFields.put("gatewayId", "30261203001");
        byte[] downlink = GatewayFrameCodec.buildPayload("30261203001", 9,
                codec.encode(9, configFields), 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(downlink, codec));

        assertEquals(2, connection.sent.size(), "0x09 should produce ACK plus 0x0A response");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(7, ack.getEventId());
        assertEquals(9, ack.getMessageId());

        TransportMessage response = GatewayFrameCodec.decodePayload(connection.sent.get(1), codec);
        assertEquals(10, response.getServiceType());
        assertEquals(7, response.getEventId(), "response must echo the config eventId");
        assertTrue(response.getMessageId() > 0);
        assertNotEquals(9, response.getMessageId(), "response needs a new transport messageId");
        assertArrayEquals(TOKEN, response.getToken());
        assertEquals(0, response.getBusiness().getBusiness().path("result").asInt());
        assertEquals("update gateway config success",
                response.getBusiness().getBusiness().path("message").asText());
        assertEquals(1, queue.size(), "response should wait for ACK under its new messageId");
    }

    @Test
    public void nodeQueryGetsNodeReportWithSameEventIdAndNewMessageId() throws Exception {
        FakeConnection connection = new FakeConnection();
        GatewayConfig config = new GatewayConfig();
        UplinkResendQueue queue = new UplinkResendQueue(config);
        DownlinkReceiver receiver = new DownlinkReceiver(config, connection,
                new ProtocolCodec(), () -> TOKEN, queue);
        ProtocolCodec codec = new ProtocolCodec();
        byte[] query = GatewayFrameCodec.buildPayload("30261203001", 11,
                new byte[0], 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(query, codec));

        assertEquals(2, connection.sent.size(), "0x0B should produce ACK plus 0x0C report");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(7, ack.getEventId());
        assertEquals(9, ack.getMessageId());

        TransportMessage report = GatewayFrameCodec.decodePayload(connection.sent.get(1), codec);
        assertEquals(12, report.getServiceType());
        assertEquals(7, report.getEventId(), "report must echo the query eventId");
        assertTrue(report.getMessageId() > 0);
        assertNotEquals(9, report.getMessageId(), "report needs a new transport messageId");
        assertArrayEquals(TOKEN, report.getToken());
        var fields = report.getBusiness().getBusiness();
        assertEquals(1, fields.path("nodeSize").asInt());
        assertEquals("c0261203001", fields.path("nodes").path(0).path("nodeId").asText());
        assertEquals(3, fields.path("nodes").path(0).path("nodeType").asInt());
        assertEquals(60, fields.path("nodes").path(0).path("reportInterval").asInt());
        assertEquals(2, fields.path("nodes").path(0).path("sensorCount").asInt());
        assertEquals(1, fields.path("nodes").path(0).path("deviceCount").asInt());
        assertEquals(1, queue.size(), "report should wait for ACK under its new messageId");
    }

    @Test
    public void nodeConfigDownlinkGetsNodeResponseWithSameEventIdAndNewMessageId() throws Exception {
        FakeConnection connection = new FakeConnection();
        GatewayConfig config = new GatewayConfig();
        UplinkResendQueue queue = new UplinkResendQueue(config);
        DownlinkReceiver receiver = new DownlinkReceiver(config, connection,
                new ProtocolCodec(), () -> TOKEN, queue);
        ProtocolCodec codec = new ProtocolCodec();
        ObjectNode nodeFields = codec.sample(13).deepCopy();
        var firstNode = nodeFields.path("nodes").path(0);
        ((ObjectNode) firstNode).put("nodeId", "NODE0000001");
        byte[] downlink = GatewayFrameCodec.buildPayload("30261203001", 13,
                codec.encode(13, nodeFields), 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(downlink, codec));

        assertEquals(2, connection.sent.size(), "0x0D should produce ACK plus 0x0E response");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(7, ack.getEventId());
        assertEquals(9, ack.getMessageId());

        TransportMessage response = GatewayFrameCodec.decodePayload(connection.sent.get(1), codec);
        assertEquals(14, response.getServiceType());
        assertEquals(7, response.getEventId(), "response must echo the config eventId");
        assertTrue(response.getMessageId() > 0);
        assertNotEquals(9, response.getMessageId(), "response needs a new transport messageId");
        assertArrayEquals(TOKEN, response.getToken());
        assertEquals(0, response.getBusiness().getBusiness().path("result").asInt());
        assertEquals("update node config success",
                response.getBusiness().getBusiness().path("message").asText());
        assertEquals(1, queue.size(), "response should wait for ACK under its new messageId");
    }

    @Test
    public void sensorQueryGetsSensorReportWithSameEventIdAndNewMessageId() throws Exception {
        FakeConnection connection = new FakeConnection();
        GatewayConfig config = new GatewayConfig();
        UplinkResendQueue queue = new UplinkResendQueue(config);
        DownlinkReceiver receiver = new DownlinkReceiver(config, connection,
                new ProtocolCodec(), () -> TOKEN, queue);
        ProtocolCodec codec = new ProtocolCodec();
        ObjectNode queryFields = codec.sample(15).deepCopy();
        queryFields.put("nodeId", "NODE0000001");
        byte[] query = GatewayFrameCodec.buildPayload("30261203001", 15,
                codec.encode(15, queryFields), 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(query, codec));

        assertEquals(2, connection.sent.size(), "0x0F should produce ACK plus 0x10 report");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(7, ack.getEventId());
        assertEquals(9, ack.getMessageId());

        TransportMessage report = GatewayFrameCodec.decodePayload(connection.sent.get(1), codec);
        assertEquals(16, report.getServiceType());
        assertEquals(7, report.getEventId(), "report must echo the query eventId");
        assertTrue(report.getMessageId() > 0);
        assertNotEquals(9, report.getMessageId(), "report needs a new transport messageId");
        assertArrayEquals(TOKEN, report.getToken());
        var fields = report.getBusiness().getBusiness();
        assertEquals(0, fields.path("result").asInt());
        assertEquals(2, fields.path("sensorSize").asInt());
        assertEquals(1, fields.path("sensors").path(0).path("channel").asInt());
        assertEquals("c126120300101",
                fields.path("sensors").path(0).path("sensorCode").asText());
        assertEquals(2, fields.path("sensors").path(1).path("channel").asInt());
        assertEquals("c126120300102",
                fields.path("sensors").path(1).path("sensorCode").asText());
        assertEquals(1, queue.size(), "report should wait for ACK under its new messageId");
    }

    @Test
    public void sensorConfigDownlinkGetsSensorResponseWithSameEventIdAndNewMessageId() throws Exception {
        FakeConnection connection = new FakeConnection();
        GatewayConfig config = new GatewayConfig();
        UplinkResendQueue queue = new UplinkResendQueue(config);
        DownlinkReceiver receiver = new DownlinkReceiver(config, connection,
                new ProtocolCodec(), () -> TOKEN, queue);
        ProtocolCodec codec = new ProtocolCodec();
        ObjectNode configFields = codec.sample(17).deepCopy();
        configFields.put("nodeId", "NODE0000001");
        var firstSensor = configFields.path("sensors").path(0);
        ((ObjectNode) firstSensor).put("sensorCode", "SENSOR0000001");
        byte[] downlink = GatewayFrameCodec.buildPayload("30261203001", 17,
                codec.encode(17, configFields), 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(downlink, codec));

        assertEquals(2, connection.sent.size(), "0x11 should produce ACK plus 0x12 response");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(7, ack.getEventId());
        assertEquals(9, ack.getMessageId());

        TransportMessage response = GatewayFrameCodec.decodePayload(connection.sent.get(1), codec);
        assertEquals(18, response.getServiceType());
        assertEquals(7, response.getEventId(), "response must echo the config eventId");
        assertTrue(response.getMessageId() > 0);
        assertNotEquals(9, response.getMessageId(), "response needs a new transport messageId");
        assertArrayEquals(TOKEN, response.getToken());
        assertEquals(0, response.getBusiness().getBusiness().path("result").asInt());
        assertEquals("update sensor config success",
                response.getBusiness().getBusiness().path("message").asText());
        assertEquals(1, queue.size(), "response should wait for ACK under its new messageId");
    }

    @Test
    public void deviceQueryGetsDeviceReportWithSameEventIdAndNewMessageId() throws Exception {
        FakeConnection connection = new FakeConnection();
        GatewayConfig config = new GatewayConfig();
        UplinkResendQueue queue = new UplinkResendQueue(config);
        DownlinkReceiver receiver = new DownlinkReceiver(config, connection,
                new ProtocolCodec(), () -> TOKEN, queue);
        ProtocolCodec codec = new ProtocolCodec();
        ObjectNode queryFields = codec.sample(19).deepCopy();
        queryFields.put("nodeId", "NODE0000001");
        byte[] query = GatewayFrameCodec.buildPayload("30261203001", 19,
                codec.encode(19, queryFields), 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(query, codec));

        assertEquals(2, connection.sent.size(), "0x13 should produce ACK plus 0x14 report");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(7, ack.getEventId());
        assertEquals(9, ack.getMessageId());

        TransportMessage report = GatewayFrameCodec.decodePayload(connection.sent.get(1), codec);
        assertEquals(20, report.getServiceType());
        assertEquals(7, report.getEventId(), "report must echo the query eventId");
        assertTrue(report.getMessageId() > 0);
        assertNotEquals(9, report.getMessageId(), "report needs a new transport messageId");
        assertArrayEquals(TOKEN, report.getToken());
        var fields = report.getBusiness().getBusiness();
        assertEquals("NODE0000001", fields.path("nodeId").asText(),
                "0x14 report echoes the query nodeId");
        assertEquals(0, fields.path("result").asInt());
        assertEquals(1, fields.path("deviceSize").asInt());
        assertEquals("c226120300101", fields.path("devices").path(0).path("deviceCode").asText());
        assertEquals(1001, fields.path("devices").path(0).path("deviceType").asInt());
        assertEquals(1, queue.size(), "report should wait for ACK under its new messageId");
    }

    @Test
    public void deviceConfigDownlinkGetsDeviceResponseWithSameEventIdAndNewMessageId() throws Exception {
        FakeConnection connection = new FakeConnection();
        GatewayConfig config = new GatewayConfig();
        UplinkResendQueue queue = new UplinkResendQueue(config);
        DownlinkReceiver receiver = new DownlinkReceiver(config, connection,
                new ProtocolCodec(), () -> TOKEN, queue);
        ProtocolCodec codec = new ProtocolCodec();
        ObjectNode configFields = codec.sample(21).deepCopy();
        configFields.put("nodeId", "NODE0000001");
        var firstDevice = configFields.path("devices").path(0);
        ((ObjectNode) firstDevice).put("deviceCode", "DEVICE0000001");
        byte[] downlink = GatewayFrameCodec.buildPayload("30261203001", 21,
                codec.encode(21, configFields), 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(downlink, codec));

        assertEquals(2, connection.sent.size(), "0x15 should produce ACK plus 0x16 response");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(7, ack.getEventId());
        assertEquals(9, ack.getMessageId());

        TransportMessage response = GatewayFrameCodec.decodePayload(connection.sent.get(1), codec);
        assertEquals(22, response.getServiceType());
        assertEquals(7, response.getEventId(), "response must echo the config eventId");
        assertTrue(response.getMessageId() > 0);
        assertNotEquals(9, response.getMessageId(), "response needs a new transport messageId");
        assertArrayEquals(TOKEN, response.getToken());
        assertEquals(0, response.getBusiness().getBusiness().path("result").asInt());
        assertEquals("update device config success",
                response.getBusiness().getBusiness().path("message").asText());
        assertEquals(1, queue.size(), "response should wait for ACK under its new messageId");
    }

    @Test
    public void sensorUploadNoticeGetsDataReportWithSameEventIdAndNewMessageId() throws Exception {
        FakeConnection connection = new FakeConnection();
        GatewayConfig config = new GatewayConfig();
        UplinkResendQueue queue = new UplinkResendQueue(config);
        DownlinkReceiver receiver = new DownlinkReceiver(config, connection,
                new ProtocolCodec(), () -> TOKEN, queue);
        ProtocolCodec codec = new ProtocolCodec();
        ObjectNode noticeFields = codec.sample(23).deepCopy();
        noticeFields.put("nodeId", "NODE0000001");
        byte[] notice = GatewayFrameCodec.buildPayload("30261203001", 23,
                codec.encode(23, noticeFields), 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(notice, codec));

        assertEquals(2, connection.sent.size(), "0x17 should produce ACK plus 0x18 report");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(7, ack.getEventId());
        assertEquals(9, ack.getMessageId());

        TransportMessage report = GatewayFrameCodec.decodePayload(connection.sent.get(1), codec);
        assertEquals(24, report.getServiceType());
        assertEquals(7, report.getEventId(), "report must echo the notice eventId");
        assertTrue(report.getMessageId() > 0);
        assertNotEquals(9, report.getMessageId(), "report needs a new transport messageId");
        assertArrayEquals(TOKEN, report.getToken());
        var fields = report.getBusiness().getBusiness();
        assertEquals("NODE0000001", fields.path("nodeId").asText(),
                "0x18 report echoes the notice nodeId");
        assertEquals(0, fields.path("collectResponse").asInt());
        assertEquals(2, fields.path("sensorSize").asInt());
        assertEquals(1, fields.path("sensors").path(0).path("channel").asInt());
        assertEquals(0, fields.path("sensors").path(0).path("channelResult").asInt());
        assertEquals(235, fields.path("sensors").path(0).path("sensorValue").asInt());
        assertEquals(2, fields.path("sensors").path(1).path("channel").asInt());
        assertEquals(0, fields.path("sensors").path(1).path("channelResult").asInt());
        assertEquals(680, fields.path("sensors").path(1).path("sensorValue").asInt());
        assertEquals(1, queue.size(), "report should wait for ACK under its new messageId");
    }

    @Test
    public void deviceControlDownlinkGetsResponseWithSameEventIdAndNewMessageId() throws Exception {
        FakeConnection connection = new FakeConnection();
        GatewayConfig config = new GatewayConfig();
        UplinkResendQueue queue = new UplinkResendQueue(config);
        DownlinkReceiver receiver = new DownlinkReceiver(config, connection,
                new ProtocolCodec(), () -> TOKEN, queue);
        ProtocolCodec codec = new ProtocolCodec();
        ObjectNode controlFields = codec.sample(25).deepCopy();
        controlFields.put("nodeId", "c0261203001");
        var firstDevice = controlFields.path("devices").path(0);
        ((ObjectNode) firstDevice).put("channel", 1);
        ((ObjectNode) firstDevice).put("action", 1);
        ((ObjectNode) firstDevice).put("value", 1);
        byte[] control = GatewayFrameCodec.buildPayload("30261203001", 25,
                codec.encode(25, controlFields), 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(control, codec));

        assertEquals(2, connection.sent.size(), "0x19 should produce ACK plus 0x1A response");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(7, ack.getEventId());
        assertEquals(9, ack.getMessageId());

        TransportMessage response = GatewayFrameCodec.decodePayload(connection.sent.get(1), codec);
        assertEquals(26, response.getServiceType());
        assertEquals(7, response.getEventId(), "response must echo the control eventId");
        assertTrue(response.getMessageId() > 0);
        assertNotEquals(9, response.getMessageId(), "response needs a new transport messageId");
        assertArrayEquals(TOKEN, response.getToken());
        var fields = response.getBusiness().getBusiness();
        assertEquals("c0261203001", fields.path("nodeId").asText());
        assertEquals(1, fields.path("controlResponse").asInt());
        assertEquals(1, fields.path("deviceSize").asInt());
        assertEquals(1, fields.path("devices").path(0).path("channel").asInt());
        assertEquals(1, fields.path("devices").path(0).path("channelResult").asInt(),
                "channelResult 1 means executed successfully");
        assertEquals(1, fields.path("devices").path(0).path("status").asInt(),
                "action 1 (on) should report status 1 (open)");
        assertEquals(1, fields.path("devices").path(0).path("value").asInt(),
                "control value should be echoed back");
        assertEquals(1, queue.size(), "response should wait for ACK under its new messageId");
    }

    @Test
    public void deviceStatusQueryGetsStatusReportWithSameEventIdAndNewMessageId() throws Exception {
        FakeConnection connection = new FakeConnection();
        GatewayConfig config = new GatewayConfig();
        UplinkResendQueue queue = new UplinkResendQueue(config);
        DownlinkReceiver receiver = new DownlinkReceiver(config, connection,
                new ProtocolCodec(), () -> TOKEN, queue);
        ProtocolCodec codec = new ProtocolCodec();
        ObjectNode queryFields = codec.sample(29).deepCopy();
        queryFields.put("nodeId", "c0261203001");
        byte[] query = GatewayFrameCodec.buildPayload("30261203001", 25,
                codec.encode(29, queryFields), 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(query, codec));

        assertEquals(2, connection.sent.size(), "0x1D should produce ACK plus 0x1A status report");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(7, ack.getEventId());

        TransportMessage report = GatewayFrameCodec.decodePayload(connection.sent.get(1), codec);
        assertEquals(26, report.getServiceType(), "status query should be answered by 0x1A");
        assertEquals(7, report.getEventId(), "report must echo the query eventId");
        assertNotEquals(9, report.getMessageId(), "report needs a new transport messageId");
        var fields = report.getBusiness().getBusiness();
        assertEquals("c0261203001", fields.path("nodeId").asText());
        assertEquals(1, fields.path("controlResponse").asInt());
        assertEquals(1, fields.path("devices").path(0).path("channelResult").asInt());
        assertTrue(fields.path("devices").path(0).has("status"), "status field must be present");
        assertTrue(fields.path("devices").path(0).has("value"), "value field must be present");
        assertEquals(1, queue.size(), "report should wait for ACK under its new messageId");
    }

    @Test
    public void taskQueryGetsTaskReportWithSameEventIdAndNewMessageId() throws Exception {
        FakeConnection connection = new FakeConnection();
        GatewayConfig config = new GatewayConfig();
        UplinkResendQueue queue = new UplinkResendQueue(config);
        DownlinkReceiver receiver = new DownlinkReceiver(config, connection,
                new ProtocolCodec(), () -> TOKEN, queue);
        ProtocolCodec codec = new ProtocolCodec();
        ObjectNode queryFields = codec.sample(33).deepCopy();
        queryFields.put("result", 0);
        byte[] query = GatewayFrameCodec.buildPayload("30261203001", 33,
                codec.encode(33, queryFields), 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(query, codec));

        assertEquals(2, connection.sent.size(), "0x21 should produce ACK plus 0x22 report");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(7, ack.getEventId());
        assertEquals(9, ack.getMessageId());

        TransportMessage report = GatewayFrameCodec.decodePayload(connection.sent.get(1), codec);
        assertEquals(34, report.getServiceType());
        assertEquals(7, report.getEventId(), "report must echo the query eventId");
        assertTrue(report.getMessageId() > 0);
        assertNotEquals(9, report.getMessageId(), "report needs a new transport messageId");
        assertArrayEquals(TOKEN, report.getToken());
        var fields = report.getBusiness().getBusiness();
        assertEquals(1, fields.path("taskCount").asInt());
        var task = fields.path("tasks").path(0);
        assertEquals(1, task.path("taskId").asInt());
        assertEquals(1, task.path("enabled").asInt());
        assertEquals(1, task.path("triggerSize").asInt());
        assertEquals(1, task.path("actionSize").asInt());
        assertEquals("c0261203001", task.path("triggers").path(0).path("nodeId").asText());
        assertEquals("c0261203001", task.path("actions").path(0).path("nodeId").asText());
        assertEquals(1, queue.size(), "report should wait for ACK under its new messageId");
    }

    @Test
    public void taskConfigDownlinkGetsResponseWithSameEventIdAndNewMessageId() throws Exception {
        FakeConnection connection = new FakeConnection();
        GatewayConfig config = new GatewayConfig();
        UplinkResendQueue queue = new UplinkResendQueue(config);
        DownlinkReceiver receiver = new DownlinkReceiver(config, connection,
                new ProtocolCodec(), () -> TOKEN, queue);
        ProtocolCodec codec = new ProtocolCodec();
        ObjectNode configFields = codec.sample(35).deepCopy();
        configFields.put("taskId", 1);
        configFields.put("enabled", 1);
        configFields.put("triggerSize", 1);
        configFields.put("actionSize", 1);
        ((ObjectNode) configFields.path("triggers").path(0)).put("nodeId", "NODE0000001");
        ((ObjectNode) configFields.path("actions").path(0)).put("nodeId", "NODE0000001");
        byte[] configDownlink = GatewayFrameCodec.buildPayload("30261203001", 35,
                codec.encode(35, configFields), 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(configDownlink, codec));

        assertEquals(2, connection.sent.size(), "0x23 should produce ACK plus 0x24 response");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(7, ack.getEventId());
        assertEquals(9, ack.getMessageId());

        TransportMessage response = GatewayFrameCodec.decodePayload(connection.sent.get(1), codec);
        assertEquals(36, response.getServiceType());
        assertEquals(7, response.getEventId(), "response must echo the config eventId");
        assertTrue(response.getMessageId() > 0);
        assertNotEquals(9, response.getMessageId(), "response needs a new transport messageId");
        assertArrayEquals(TOKEN, response.getToken());
        var fields = response.getBusiness().getBusiness();
        assertEquals(0, fields.path("result").asInt());
        assertEquals("update task config success", fields.path("message").asText());
        assertEquals(1, queue.size(), "response should wait for ACK under its new messageId");
    }

    @Test
    public void upgradeDownlinkGetsStatusWithSameEventIdAndNewMessageId() throws Exception {
        FakeConnection connection = new FakeConnection();
        GatewayConfig config = new GatewayConfig();
        UplinkResendQueue queue = new UplinkResendQueue(config);
        DownlinkReceiver receiver = new DownlinkReceiver(config, connection,
                new ProtocolCodec(), () -> TOKEN, queue);
        ProtocolCodec codec = new ProtocolCodec();
        ObjectNode upgradeFields = codec.sample(91).deepCopy();
        upgradeFields.put("id", "FW-e2e-5B-0001");
        upgradeFields.put("appType", 2);
        upgradeFields.put("upgradeType", 1);
        upgradeFields.put("version", "1.2.3");
        upgradeFields.put("url", "http://127.0.0.1/firmware.bin");
        upgradeFields.put("packageSize", 12345);
        upgradeFields.put("md5", "0123456789abcdef");
        byte[] downlink = GatewayFrameCodec.buildPayload("30261203001", 91,
                codec.encode(91, upgradeFields), 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(downlink, codec));

        assertEquals(2, connection.sent.size(), "0x5B should produce ACK plus 0x5C status");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(7, ack.getEventId());
        assertEquals(9, ack.getMessageId());

        TransportMessage status = GatewayFrameCodec.decodePayload(connection.sent.get(1), codec);
        assertEquals(92, status.getServiceType());
        assertEquals(7, status.getEventId(), "status must echo the upgrade eventId");
        assertTrue(status.getMessageId() > 0);
        assertNotEquals(9, status.getMessageId(), "status needs a new transport messageId");
        assertArrayEquals(TOKEN, status.getToken());
        var fields = status.getBusiness().getBusiness();
        assertEquals("FW-e2e-5B-0001", fields.path("id").asText());
        assertEquals(2, fields.path("appType").asInt());
        assertEquals(5, fields.path("status").asInt());
        assertEquals(100, fields.path("percent").asInt());
        assertEquals("c0261203001", fields.path("nodeId").asText());
        assertEquals(1, queue.size(), "status should wait for ACK under its new messageId");
    }

    @Test
    public void rebootDownlinkGetsAckAndNotifiesRebootListener() throws Exception {
        FakeConnection connection = new FakeConnection();
        DownlinkReceiver receiver = receiver(connection);
        RecordingRebootListener listener = new RecordingRebootListener();
        receiver.setRebootListener(listener);
        ProtocolCodec codec = new ProtocolCodec();
        ObjectNode rebootFields = codec.sample(99).deepCopy();
        rebootFields.put("appType", 1);
        rebootFields.put("action", 9);
        byte[] downlink = GatewayFrameCodec.buildPayload("30261203001", 99,
                codec.encode(99, rebootFields), 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(downlink, codec));

        assertEquals(1, connection.sent.size(), "0x63 is downlink-only: ACK but no business uplink");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(7, ack.getEventId());
        assertEquals(9, ack.getMessageId());
        assertEquals(1, listener.calls.size());
        RebootCall call = listener.calls.get(0);
        assertEquals(7, call.eventId);
        assertEquals(9, call.messageId);
        assertEquals(1, call.downlink.path("appType").asInt());
        assertEquals(9, call.downlink.path("action").asInt());
    }

    @Test
    public void timeSyncResponseDownlinkGetsAckOnly() throws Exception {
        FakeConnection connection = new FakeConnection();
        DownlinkReceiver receiver = receiver(connection);
        ProtocolCodec codec = new ProtocolCodec();
        // 平台回显 0x04 的同一 eventId，六个 u8 时间字段（year 两位，2026 -> 26）
        ObjectNode timeFields = codec.sample(3).deepCopy();
        timeFields.put("year", 26);
        timeFields.put("month", 12);
        timeFields.put("date", 4);
        timeFields.put("hour", 10);
        timeFields.put("minute", 20);
        timeFields.put("second", 30);
        byte[] downlink = GatewayFrameCodec.buildPayload("30261203001", 3,
                codec.encode(3, timeFields), 12345, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(downlink, codec));

        assertEquals(1, connection.sent.size(),
                "0x03 is downlink-only: transport ACK but no business uplink");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(12345, ack.getEventId(), "ACK echoes the time-sync eventId");
        assertEquals(9, ack.getMessageId());
    }

    @Test
    public void faultControlNoResponseSuppressesFeedbackButKeepsAck() throws Exception {
        FakeConnection connection = new FakeConnection();
        GatewayConfig config = new GatewayConfig();
        config.setFaultControl(com.iot.gatewaymock.config.FaultControlMode.NO_RESPONSE);
        UplinkResendQueue queue = new UplinkResendQueue(config);
        DownlinkReceiver receiver = new DownlinkReceiver(config, connection,
                new ProtocolCodec(), () -> TOKEN, queue);
        ProtocolCodec codec = new ProtocolCodec();
        ObjectNode controlFields = codec.sample(25).deepCopy();
        controlFields.put("nodeId", "c0261203001");
        byte[] control = GatewayFrameCodec.buildPayload("30261203001", 25,
                codec.encode(25, controlFields), 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(control, codec));

        assertEquals(1, connection.sent.size(), "fault no-response: only transport ACK");
        TransportMessage ack = GatewayFrameCodec.decodePayload(connection.sent.get(0), codec);
        assertEquals(0, ack.getServiceType());
        assertEquals(0, queue.size(), "suppressed feedback must not enter resend queue");
    }

    @Test
    public void faultControlFailReportsFailureChannelResult() throws Exception {
        FakeConnection connection = new FakeConnection();
        GatewayConfig config = new GatewayConfig();
        config.setFaultControl(com.iot.gatewaymock.config.FaultControlMode.FAIL);
        UplinkResendQueue queue = new UplinkResendQueue(config);
        DownlinkReceiver receiver = new DownlinkReceiver(config, connection,
                new ProtocolCodec(), () -> TOKEN, queue);
        ProtocolCodec codec = new ProtocolCodec();
        ObjectNode controlFields = codec.sample(25).deepCopy();
        controlFields.put("nodeId", "c0261203001");
        var firstDevice = controlFields.path("devices").path(0);
        ((ObjectNode) firstDevice).put("channel", 1);
        ((ObjectNode) firstDevice).put("action", 1);
        ((ObjectNode) firstDevice).put("value", 1);
        byte[] control = GatewayFrameCodec.buildPayload("30261203001", 25,
                codec.encode(25, controlFields), 7, 9, TOKEN);

        receiver.accept(GatewayFrameCodec.decodePayload(control, codec));

        assertEquals(2, connection.sent.size(), "fault fail still answers with 0x1A");
        TransportMessage response = GatewayFrameCodec.decodePayload(connection.sent.get(1), codec);
        assertEquals(26, response.getServiceType());
        var fields = response.getBusiness().getBusiness();
        assertEquals(1, fields.path("controlResponse").asInt());
        assertEquals(2, fields.path("devices").path(0).path("channelResult").asInt(),
                "fault fail must report non-success channelResult");
        assertEquals(1, queue.size());
    }

    @Test
    public void gatewayInfoReportIsStablePerDeviceAndRandomized() {
        ProtocolCodec codec = new ProtocolCodec();
        JsonNode first = com.iot.gatewaymock.model.GatewayVirtualProfile
                .gatewayInfoReport(codec, "30261203001");
        JsonNode second = com.iot.gatewaymock.model.GatewayVirtualProfile
                .gatewayInfoReport(codec, "30261203001");
        JsonNode other = com.iot.gatewaymock.model.GatewayVirtualProfile
                .gatewayInfoReport(codec, "30261203002");

        assertEquals(first.path("gatewayMcuid").asText(), second.path("gatewayMcuid").asText(),
                "mcuid must be stable per device");
        assertNotEquals(first.path("gatewayMcuid").asText(), other.path("gatewayMcuid").asText(),
                "mcuid must differ between devices");
        assertEquals(12, first.path("gatewayMcuid").asText().length());
        assertEquals("30261203001", first.path("gatewayId").asText());

        int memoryTotal = first.path("memoryTotal").asInt();
        int memoryUsed = first.path("memoryUsed").asInt();
        assertTrue(memoryTotal >= 8192 && memoryTotal <= 16384);
        assertTrue(memoryUsed > 0 && memoryUsed < memoryTotal);
        int flashTotal = first.path("flashTotal").asInt();
        int flashUsed = first.path("flashUsed").asInt();
        assertTrue(flashUsed > 0 && flashUsed < flashTotal);
        String battery = first.path("battery").asText();
        assertEquals(8, battery.length(), "battery is a 4-byte hex float voltage");
        int adapter = first.path("adapterExists").asInt();
        int charging = first.path("chargingEnabled").asInt();
        assertTrue(adapter == 0 || adapter == 1);
        assertTrue(charging == 0 || charging == 1);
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

    private static final class RecordingRebootListener implements DownlinkReceiver.RebootListener {
        final List<RebootCall> calls = new ArrayList<>();

        @Override public void onReboot(int eventId, int messageId, JsonNode downlink) {
            calls.add(new RebootCall(eventId, messageId, downlink));
        }
    }

    private static final class RebootCall {
        final int eventId;
        final int messageId;
        final JsonNode downlink;

        RebootCall(int eventId, int messageId, JsonNode downlink) {
            this.eventId = eventId;
            this.messageId = messageId;
            this.downlink = downlink;
        }
    }
}
