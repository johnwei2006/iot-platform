package com.iot.gatewaymock.flow;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.iot.gatewaymock.codec.GatewayFrameCodec;
import com.iot.gatewaymock.codec.ProtocolCodec;
import com.iot.gatewaymock.config.GatewayConfig;
import com.iot.gatewaymock.model.TransportMessage;
import com.iot.gatewaymock.net.DownlinkReceiver;
import com.iot.gatewaymock.net.GatewayConnection;
import com.iot.gatewaymock.uplink.UplinkResendQueue;

/**
 * --flow 本地闭环演示：不依赖 ProxyTcp / RabbitMQ / MySQL，按界面下发顺序驱动
 * GatewayMock 的 DownlinkReceiver，校验 17 个上行 service 全部产生业务上行。
 */
public final class LocalFlowRunner {

    private static final Logger log = LoggerFactory.getLogger(LocalFlowRunner.class);

    private static final int TIME_SYNC_RESPONSE = 3;
    private static final int TIME_SYNC_REQUEST = 4;
    private static final int INFO_QUERY = 5;
    private static final int INFO_REPORT = 6;
    private static final int CONFIG_QUERY = 7;
    private static final int CONFIG_REPORT = 8;
    private static final int CONFIG = 9;
    private static final int CONFIG_RESPONSE = 10;
    private static final int NODE_QUERY = 11;
    private static final int NODE_REPORT = 12;
    private static final int NODE_CONFIG = 13;
    private static final int NODE_RESPONSE = 14;
    private static final int SENSOR_QUERY = 15;
    private static final int SENSOR_REPORT = 16;
    private static final int SENSOR_CONFIG = 17;
    private static final int SENSOR_RESPONSE = 18;
    private static final int SENSOR_DATA_NOTICE = 23;
    private static final int SENSOR_DATA_REPORT = 24;
    private static final int DEVICE_CONTROL = 25;
    private static final int DEVICE_CONTROL_RESPONSE = 26;
    private static final int DEVICE_STATUS_QUERY = 29;
    private static final int TASK_QUERY = 33;
    private static final int TASK_REPORT = 34;
    private static final int TASK_CONFIG = 35;
    private static final int TASK_RESPONSE = 36;
    private static final int TASK_LIST = 37;
    private static final int TASK_LIST_RESPONSE = 38;
    private static final int UPGRADE = 91;
    private static final int UPGRADE_STATUS = 92;

    private static final Set<Integer> EXPECTED_UPLINKS = new LinkedHashSet<>(Arrays.asList(
            1, TIME_SYNC_REQUEST, INFO_REPORT, CONFIG_REPORT, CONFIG_RESPONSE,
            NODE_REPORT, NODE_RESPONSE, SENSOR_REPORT, SENSOR_RESPONSE,
            20, 22, SENSOR_DATA_REPORT, DEVICE_CONTROL_RESPONSE,
            TASK_REPORT, TASK_RESPONSE, TASK_LIST_RESPONSE, UPGRADE_STATUS));

    private LocalFlowRunner() {
    }

    public static void run(GatewayConfig config, ProtocolCodec codec) {
        byte[] token = config.getMasterToken() == null
                ? new byte[GatewayFrameCodec.TOKEN_LENGTH]
                : config.getMasterToken().getBytes(StandardCharsets.US_ASCII);
        LoopbackConnection connection = new LoopbackConnection(codec);
        UplinkResendQueue queue = new UplinkResendQueue(config);
        DownlinkReceiver receiver = new DownlinkReceiver(config, connection, codec, () -> token, queue);
        Set<Integer> observed = new LinkedHashSet<>();
        int eventId = 1000;
        int messageId = 2000;

        log.info("=== GatewayMock local flow demo start: gateway={} node={} ===",
                config.getDeviceId(), config.getNodeId());

        emitDirectUplink(config, codec, connection, observed, 1, "heartbeat", eventId++, messageId++);
        emitDirectUplink(config, codec, connection, observed, TIME_SYNC_REQUEST, "time sync request",
                eventId++, messageId++);
        sendTimeSyncResponse(config, codec, connection, receiver, eventId++, messageId++);

        step(config, codec, connection, receiver, observed, "gateway info query -> info report",
                INFO_QUERY, codec.sample(INFO_QUERY), INFO_REPORT, eventId++, messageId++);
        step(config, codec, connection, receiver, observed, "gateway config query -> config report",
                CONFIG_QUERY, codec.sample(CONFIG_QUERY), CONFIG_REPORT, eventId++, messageId++);
        step(config, codec, connection, receiver, observed, "gateway remote config -> config response",
                CONFIG, configFields(codec), CONFIG_RESPONSE, eventId++, messageId++);

        step(config, codec, connection, receiver, observed, "node config query -> node report",
                NODE_QUERY, codec.sample(NODE_QUERY), NODE_REPORT, eventId++, messageId++);
        step(config, codec, connection, receiver, observed, "node remote config -> node response",
                NODE_CONFIG, nodeConfigFields(codec), NODE_RESPONSE, eventId++, messageId++);

        step(config, codec, connection, receiver, observed, "sensor config query -> sensor report",
                SENSOR_QUERY, codec.sample(SENSOR_QUERY), SENSOR_REPORT, eventId++, messageId++);
        step(config, codec, connection, receiver, observed, "sensor remote config -> sensor response",
                SENSOR_CONFIG, sensorConfigFields(codec), SENSOR_RESPONSE, eventId++, messageId++);

        step(config, codec, connection, receiver, observed, "device config query -> device report",
                19, codec.sample(19), 20, eventId++, messageId++);
        step(config, codec, connection, receiver, observed, "device remote config -> device response",
                21, deviceConfigFields(codec), 22, eventId++, messageId++);

        step(config, codec, connection, receiver, observed, "sensor data notice -> sensor data report",
                SENSOR_DATA_NOTICE, codec.sample(SENSOR_DATA_NOTICE), SENSOR_DATA_REPORT,
                eventId++, messageId++);
        step(config, codec, connection, receiver, observed, "device remote control -> control response",
                DEVICE_CONTROL, deviceControlFields(codec), DEVICE_CONTROL_RESPONSE,
                eventId++, messageId++);
        step(config, codec, connection, receiver, observed, "device status query -> device status report",
                DEVICE_STATUS_QUERY, deviceStatusQueryFields(codec), DEVICE_CONTROL_RESPONSE,
                eventId++, messageId++);

        step(config, codec, connection, receiver, observed, "task config query -> task config report",
                TASK_QUERY, codec.sample(TASK_QUERY), TASK_REPORT, eventId++, messageId++);
        step(config, codec, connection, receiver, observed, "task remote config -> task response",
                TASK_CONFIG, codec.sample(TASK_CONFIG), TASK_RESPONSE, eventId++, messageId++);
        step(config, codec, connection, receiver, observed, "task list deploy -> task list response",
                TASK_LIST, taskListFields(codec), TASK_LIST_RESPONSE, eventId++, messageId++);
        step(config, codec, connection, receiver, observed, "gateway upgrade -> upgrade status",
                UPGRADE, upgradeFields(codec), UPGRADE_STATUS, eventId++, messageId++);

        Set<Integer> missing = new LinkedHashSet<>(EXPECTED_UPLINKS);
        missing.removeAll(observed);
        log.info("=== local flow summary: observed={} expected={} missing={} ===",
                observed.size(), EXPECTED_UPLINKS.size(), missing);
        if (!missing.isEmpty()) {
            throw new IllegalStateException("local flow missing uplink serviceTypes: " + missing);
        }
        log.info("=== GatewayMock local flow demo PASS ===");
    }

    private static void emitDirectUplink(GatewayConfig config, ProtocolCodec codec,
                                         LoopbackConnection connection, Set<Integer> observed,
                                         int serviceType, String label, int eventId, int messageId) {
        try {
            byte[] serviceData = codec.encode(serviceType, codec.sample(serviceType));
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), config.getNodeId(),
                    serviceType, GatewayFrameCodec.SERVICE_VERSION, ProtocolCodec.ENCODING_BINARY,
                    ProtocolCodec.PROTOCOL_VERSION_1, ProtocolCodec.ENCRYPTION_NONE,
                    eventId, messageId, token(config), serviceData);
            connection.sent.add(payload);
            TransportMessage message = GatewayFrameCodec.decodePayload(payload, codec);
            observed.add(message.getServiceType());
            log.info("uplink {}: type={} (0x{}) eventId={} messageId={}", label, serviceType,
                    hex(serviceType), eventId, messageId);
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("failed to emit " + label, e);
        }
    }

    private static void sendTimeSyncResponse(GatewayConfig config, ProtocolCodec codec,
                                             LoopbackConnection connection,
                                             DownlinkReceiver receiver, int eventId, int messageId) {
        JsonNode decoded = codec.sample(TIME_SYNC_RESPONSE).deepCopy();
        if (decoded instanceof ObjectNode) {
            ObjectNode node = (ObjectNode) decoded;
            node.put("year", 26);
            node.put("month", 12);
            node.put("date", 21);
            node.put("hour", 10);
            node.put("minute", 0);
            node.put("second", 0);
        }
        send(config, codec, connection, receiver, "time sync response", TIME_SYNC_RESPONSE,
                decoded, 0, eventId, messageId);
    }

    private static void step(GatewayConfig config, ProtocolCodec codec, LoopbackConnection connection,
                             DownlinkReceiver receiver, Set<Integer> observed, String label,
                             int downlinkType, JsonNode decoded, int expectedUplink,
                             int eventId, int messageId) {
        int before = connection.sent.size();
        send(config, codec, connection, receiver, label, downlinkType, decoded, expectedUplink,
                eventId, messageId);
        List<Integer> produced = new ArrayList<>();
        try {
            for (int i = before; i < connection.sent.size(); i++) {
                TransportMessage sent = GatewayFrameCodec.decodePayload(connection.sent.get(i), codec);
                if (sent.getServiceType() != ProtocolCodec.SERVICE_ACK) {
                    produced.add(sent.getServiceType());
                    observed.add(sent.getServiceType());
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("failed to decode produced uplinks for " + label, e);
        }
        if (!produced.contains(expectedUplink)) {
            throw new IllegalStateException(label + " expected uplink " + hex(expectedUplink)
                    + " but got " + produced);
        }
        log.info("flow step OK: {} -> uplink {} (0x{})", label, expectedUplink, hex(expectedUplink));
    }

    private static void send(GatewayConfig config, ProtocolCodec codec, LoopbackConnection connection,
                             DownlinkReceiver receiver, String label, int serviceType,
                             JsonNode decoded, int expectedUplink, int eventId, int messageId) {
        try {
            byte[] serviceData = codec.encode(serviceType, decoded);
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), config.getNodeId(),
                    serviceType, GatewayFrameCodec.SERVICE_VERSION, ProtocolCodec.ENCODING_BINARY,
                    ProtocolCodec.PROTOCOL_VERSION_1, ProtocolCodec.ENCRYPTION_NONE,
                    eventId, messageId, token(config), serviceData);
            TransportMessage message = GatewayFrameCodec.decodePayload(payload, codec);
            log.info("downlink {}: type={} (0x{}) eventId={} messageId={} expectedUplink={}",
                    label, serviceType, hex(serviceType), eventId, messageId,
                    expectedUplink == 0 ? "-" : hex(expectedUplink));
            receiver.accept(message);
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("failed to drive " + label, e);
        }
    }

    private static byte[] token(GatewayConfig config) {
        if (config.getMasterToken() != null) {
            return Arrays.copyOf(config.getMasterToken().getBytes(StandardCharsets.US_ASCII),
                    GatewayFrameCodec.TOKEN_LENGTH);
        }
        if (config.getAuthSecret() != null) {
            return Arrays.copyOf(config.getAuthSecret().getBytes(StandardCharsets.US_ASCII),
                    GatewayFrameCodec.TOKEN_LENGTH);
        }
        return new byte[GatewayFrameCodec.TOKEN_LENGTH];
    }

    private static JsonNode configFields(ProtocolCodec codec) {
        JsonNode node = codec.sample(CONFIG).deepCopy();
        if (node instanceof ObjectNode) {
            ((ObjectNode) node).put("gatewayId", "30261203001");
        }
        return node;
    }

    private static JsonNode nodeConfigFields(ProtocolCodec codec) {
        JsonNode node = codec.sample(NODE_CONFIG).deepCopy();
        if (node instanceof ObjectNode) {
            ((ObjectNode) node).put("nodeId", "c0261203001");
        }
        return node;
    }

    private static JsonNode sensorConfigFields(ProtocolCodec codec) {
        JsonNode node = codec.sample(SENSOR_CONFIG).deepCopy();
        if (node instanceof ObjectNode) {
            ((ObjectNode) node).put("nodeId", "c0261203001");
        }
        return node;
    }

    private static JsonNode deviceConfigFields(ProtocolCodec codec) {
        JsonNode node = codec.sample(21).deepCopy();
        if (node instanceof ObjectNode) {
            ((ObjectNode) node).put("nodeId", "c0261203001");
        }
        return node;
    }

    private static JsonNode deviceControlFields(ProtocolCodec codec) {
        JsonNode node = codec.sample(DEVICE_CONTROL).deepCopy();
        if (node instanceof ObjectNode) {
            ObjectNode root = (ObjectNode) node;
            root.put("nodeId", "c0261203001");
            JsonNode devices = root.path("devices");
            if (devices.isArray() && devices.size() > 0 && devices.path(0) instanceof ObjectNode) {
                ObjectNode first = (ObjectNode) devices.path(0);
                first.put("channel", 1);
                first.put("action", 1);
                first.put("value", 1);
            }
        }
        return node;
    }

    private static JsonNode deviceStatusQueryFields(ProtocolCodec codec) {
        JsonNode node = codec.sample(DEVICE_STATUS_QUERY).deepCopy();
        if (node instanceof ObjectNode) {
            ((ObjectNode) node).put("nodeId", "c0261203001");
        }
        return node;
    }

    private static JsonNode taskListFields(ProtocolCodec codec) {
        JsonNode node = codec.sample(TASK_LIST).deepCopy();
        if (node instanceof ObjectNode) {
            ObjectNode root = (ObjectNode) node;
            root.put("taskCount", 1);
            JsonNode tasks = root.path("tasks");
            if (tasks.isArray() && tasks.size() > 0 && tasks.path(0) instanceof ObjectNode) {
                ((ObjectNode) tasks.path(0)).put("taskId", 1);
            }
        }
        return node;
    }

    private static JsonNode upgradeFields(ProtocolCodec codec) {
        JsonNode node = codec.sample(UPGRADE).deepCopy();
        if (node instanceof ObjectNode) {
            ObjectNode root = (ObjectNode) node;
            if (root.has("id")) {
                root.put("id", "UPG-FLOW-001");
            }
            if (root.has("appType")) {
                root.put("appType", 1);
            }
        }
        return node;
    }

    private static String hex(int serviceType) {
        return String.format("%02X", serviceType);
    }

    private static final class LoopbackConnection implements GatewayConnection {
        private final ProtocolCodec codec;
        private final List<byte[]> sent = new ArrayList<>();

        private LoopbackConnection(ProtocolCodec codec) { this.codec = codec; }

        @Override public void connect() { }
        @Override public boolean isConnected() { return true; }
        @Override public void send(byte[] payload) { sent.add(payload); }
        @Override public void addListener(Consumer<TransportMessage> listener) { }
        @Override public void removeListener(Consumer<TransportMessage> listener) { }
        @Override public void setLinkListener(Runnable onBroken) { }
        @Override public void close() { }

        private ProtocolCodec codec() { return codec; }
    }
}
