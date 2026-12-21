package com.iot.gatewaymock.net;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.iot.gatewaymock.codec.DecodeResult;
import com.iot.gatewaymock.codec.GatewayFrameCodec;
import com.iot.gatewaymock.codec.ProtocolCodec;
import com.iot.gatewaymock.config.FaultControlMode;
import com.iot.gatewaymock.config.GatewayConfig;
import com.iot.gatewaymock.model.DeviceSimRuntime;
import com.iot.gatewaymock.model.GatewayVirtualProfile;
import com.iot.gatewaymock.model.TransportMessage;
import com.iot.gatewaymock.uplink.UplinkResendQueue;

/** 网关侧下行处理：解码业务字段、对业务下行回 ACK、识别 NAK 与重复报文。 */
public final class DownlinkReceiver implements Consumer<TransportMessage> {

    private static final Logger log = LoggerFactory.getLogger(DownlinkReceiver.class);
    private static final int MAX_SEEN_EVENTS = 4096;
    private static final int GATEWAY_TIME_SYNC_RESPONSE = 3;
    private static final int GATEWAY_INFO_QUERY = 5;
    private static final int GATEWAY_INFO_REPORT = 6;
    private static final int GATEWAY_CONFIG_QUERY = 7;
    private static final int GATEWAY_CONFIG_REPORT = 8;
    private static final int GATEWAY_CONFIG = 9;
    private static final int GATEWAY_CONFIG_RESPONSE = 10;
    private static final int GATEWAY_CONFIG_NODE_QUERY = 11;
    private static final int GATEWAY_CONFIG_NODE_REPORT = 12;
    private static final int GATEWAY_CONFIG_NODE = 13;
    private static final int GATEWAY_CONFIG_NODE_RESPONSE = 14;
    private static final int GATEWAY_CONFIG_SENSOR_QUERY = 15;
    private static final int GATEWAY_CONFIG_SENSOR_REPORT = 16;
    private static final int GATEWAY_CONFIG_SENSOR = 17;
    private static final int GATEWAY_CONFIG_SENSOR_RESPONSE = 18;
    private static final int GATEWAY_CONFIG_DEVICE_QUERY = 19;
    private static final int GATEWAY_CONFIG_DEVICE_REPORT = 20;
    private static final int GATEWAY_CONFIG_DEVICE = 21;
    private static final int GATEWAY_CONFIG_DEVICE_RESPONSE = 22;
    private static final int GATEWAY_SENSOR_DATA_UPLOAD_NOTICE = 23;
    private static final int GATEWAY_SENSOR_DATA_REPORT = 24;
    private static final int GATEWAY_DEVICE_CONTROL = 25;
    private static final int GATEWAY_DEVICE_CONTROL_RESPONSE = 26;
    private static final int GATEWAY_DEVICE_STATUS_QUERY = 29;
    private static final int GATEWAY_CONFIG_TASK_QUERY = 33;
    private static final int GATEWAY_CONFIG_TASK_REPORT = 34;
    private static final int GATEWAY_CONFIG_TASK = 35;
    private static final int GATEWAY_CONFIG_TASK_RESPONSE = 36;
    private static final int GATEWAY_CONFIG_TASK_LIST = 37;
    private static final int GATEWAY_CONFIG_TASK_LIST_RESPONSE = 38;
    private static final int GATEWAY_UPGRADE = 91;
    private static final int GATEWAY_UPGRADE_STATUS = 92;
    private static final int GATEWAY_REBOOT = 99;
    /** 0x1A 通道执行结果：1-执行成功；2-执行失败（故障注入 fail 模式使用）。 */
    private static final int RESULT_OK = 1;
    private static final int RESULT_FAIL = 2;
    private static final SecureRandom ID_RANDOM = new SecureRandom();

    /**
     * 0x1A 设备状态字段（1-开；2-关）按动作推导：1-打开→开，2-关闭→关，
     * 其余动作（停止/设置）视为保持原状态（关）。
     */
    private static int deviceStatusByAction(int action) {
        return action == 1 ? 1 : 2;
    }

    /** 下行报文里的业务 nodeId；缺失时回退配置 nodeId（画像模式已设为首节点）。 */
    private String reportNodeId(JsonNode downlink) {
        String nodeId = downlink == null ? null : downlink.path("nodeId").asText(null);
        if (nodeId != null && !nodeId.isEmpty()) {
            return nodeId;
        }
        return GatewayVirtualProfile.nodeId(config.getNodeId());
    }

    private final GatewayConfig config;
    private final GatewayConnection connection;
    private final ProtocolCodec codec;
    private final Supplier<byte[]> tokenSupplier;
    private final UplinkResendQueue resendQueue;
    /** 幂等按业务事件去重：eventId<=0 时才退回传输标识 messageId。 */
    private final Set<Integer> seenEventIds = new LinkedHashSet<>();
    private int processedBusinessCount;

    private volatile AckListener ackListener = NOOP_LISTENER;
    private volatile RebootListener rebootListener = NOOP_REBOOT_LISTENER;

    public DownlinkReceiver(GatewayConfig config, GatewayConnection connection,
                            ProtocolCodec codec, Supplier<byte[]> tokenSupplier) {
        this(config, connection, codec, tokenSupplier, null);
    }

    public DownlinkReceiver(GatewayConfig config, GatewayConnection connection,
                            ProtocolCodec codec, Supplier<byte[]> tokenSupplier,
                            UplinkResendQueue resendQueue) {
        this.config = config;
        this.connection = connection;
        this.codec = codec;
        this.tokenSupplier = tokenSupplier;
        this.resendQueue = resendQueue;
    }

    public void setAckListener(AckListener listener) {
        this.ackListener = listener == null ? NOOP_LISTENER : listener;
    }

    public void setRebootListener(RebootListener listener) {
        this.rebootListener = listener == null ? NOOP_REBOOT_LISTENER : listener;
    }

    @Override
    public void accept(TransportMessage message) {
        int serviceType = message.getServiceType();
        if (serviceType == ProtocolCodec.SERVICE_ACK) {
            handleAck(message);
            return;
        }
        if (serviceType == GatewayAuthenticator.AUTH_RESPONSE
                || serviceType == GatewayAuthenticator.AUTH_REQUEST) {
            return;
        }

        int eventId = message.getEventId();
        int dedupeKey = eventId > 0 ? eventId : message.getMessageId();
        boolean duplicate = !seenEventIds.add(dedupeKey);
        if (seenEventIds.size() > MAX_SEEN_EVENTS) {
            int oldest = seenEventIds.iterator().next();
            seenEventIds.remove(oldest);
        }
        DecodeResult business = message.getBusiness();
        if (!duplicate) {
            processedBusinessCount++;
            log.info("downlink eventId={} messageId={} type={} (0x{}) {} status={} encoding={} bytes={}{}",
                    eventId, message.getMessageId(), serviceType,
                    String.format("%02X", serviceType), codec.name(serviceType),
                    business == null ? "-" : business.getStatus(),
                    message.getServiceDataEncoding(), message.getServiceData().length,
                    business == null || business.getBusiness() == null ? ""
                            : " fields=" + compact(business.getBusiness().toString()));
        } else {
            log.debug("duplicate downlink eventId={} messageId={} type={} (0x{})",
                    eventId, message.getMessageId(), serviceType,
                    String.format("%02X", serviceType));
        }

        try {
            byte[] ack = GatewayFrameCodec.buildPayload(config.getDeviceId(),
                    ProtocolCodec.SERVICE_ACK, new byte[0],
                    eventId, message.getMessageId(), tokenSupplier.get());
            connection.send(ack);
        } catch (IOException e) {
            log.warn("failed to send SERVICE_ACK for eventId={} messageId={}: {}",
                    eventId, message.getMessageId(), e.getMessage());
        }
        if (!duplicate && serviceType == GATEWAY_INFO_QUERY) {
            sendGatewayInfoReport(eventId, message.getMessageId());
        } else if (!duplicate && serviceType == GATEWAY_CONFIG_QUERY) {
            sendGatewayConfigReport(eventId, message.getMessageId());
        } else if (!duplicate && serviceType == GATEWAY_CONFIG) {
            sendGatewayConfigResponse(eventId, message.getMessageId());
        } else if (!duplicate && serviceType == GATEWAY_CONFIG_NODE_QUERY) {
            sendGatewayNodeReport(eventId, message.getMessageId());
        } else if (!duplicate && serviceType == GATEWAY_CONFIG_NODE) {
            sendGatewayNodeResponse(eventId, message.getMessageId());
        } else if (!duplicate && serviceType == GATEWAY_CONFIG_SENSOR_QUERY) {
            sendGatewaySensorReport(eventId, message.getMessageId(),
                    business == null ? null : business.getBusiness());
        } else if (!duplicate && serviceType == GATEWAY_CONFIG_SENSOR) {
            sendGatewaySensorResponse(eventId, message.getMessageId());
        } else if (!duplicate && serviceType == GATEWAY_CONFIG_DEVICE_QUERY) {
            sendGatewayDeviceReport(eventId, message.getMessageId(),
                    business == null ? null : business.getBusiness());
        } else if (!duplicate && serviceType == GATEWAY_CONFIG_DEVICE) {
            sendGatewayDeviceResponse(eventId, message.getMessageId());
        } else if (!duplicate && serviceType == GATEWAY_SENSOR_DATA_UPLOAD_NOTICE) {
            sendSensorDataReport(eventId, message.getMessageId(),
                    business == null ? null : business.getBusiness());
        } else if (!duplicate && serviceType == GATEWAY_DEVICE_CONTROL) {
            sendDeviceControlResponse(eventId, message.getMessageId(),
                    business == null ? null : business.getBusiness());
        } else if (!duplicate && serviceType == GATEWAY_DEVICE_STATUS_QUERY) {
            sendDeviceStatusReport(eventId, message.getMessageId(),
                    business == null ? null : business.getBusiness());
        } else if (!duplicate && serviceType == GATEWAY_CONFIG_TASK_QUERY) {
            sendTaskConfigReport(eventId, message.getMessageId());
        } else if (!duplicate && serviceType == GATEWAY_CONFIG_TASK) {
            sendTaskConfigResponse(eventId, message.getMessageId());
        } else if (!duplicate && serviceType == GATEWAY_CONFIG_TASK_LIST) {
            sendTaskListResponse(eventId, message.getMessageId(),
                    business == null ? null : business.getBusiness());
        } else if (!duplicate && serviceType == GATEWAY_UPGRADE) {
            sendGatewayUpgradeStatus(eventId, message.getMessageId(),
                    business == null ? null : business.getBusiness());
        } else if (!duplicate && serviceType == GATEWAY_REBOOT) {
            rebootListener.onReboot(eventId, message.getMessageId(),
                    business == null ? null : business.getBusiness());
        } else if (!duplicate && serviceType == GATEWAY_TIME_SYNC_RESPONSE) {
            logTimeSyncApplied(eventId, business == null ? null : business.getBusiness());
        }
    }

    /**
     * 0x03 时间同步反馈：0x04 申请的响应，回显同一 eventId；无网关业务上行响应，
     * 传输层 ACK 已由通用逻辑完成，此处仅按固件 20YY 约定记录校时结果。
     */
    private void logTimeSyncApplied(int eventId, JsonNode downlink) {
        if (downlink == null || downlink.path("year").isMissingNode()) {
            log.warn("time sync response missing fields: eventId={}", eventId);
            return;
        }
        int year = downlink.path("year").asInt();
        String time = String.format("%04d-%02d-%02d %02d:%02d:%02d",
                year < 100 ? 2000 + year : year,
                downlink.path("month").asInt(), downlink.path("date").asInt(),
                downlink.path("hour").asInt(), downlink.path("minute").asInt(),
                downlink.path("second").asInt());
        log.info("time sync applied: eventId={} time={}", eventId, time);
    }

    /** 0x05 查询 -> 0x06 上报：eventId 原样回显，messageId 作为新传输标识重新生成。 */
    private void sendGatewayInfoReport(int eventId, int queryMessageId) {
        try {
            JsonNode sample = GatewayVirtualProfile.gatewayInfoReport(codec, config.getDeviceId());
            byte[] serviceData = codec.encode(GATEWAY_INFO_REPORT, sample);
            int reportMessageId = nextReportMessageId(queryMessageId);
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), config.getNodeId(),
                    GATEWAY_INFO_REPORT, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, reportMessageId,
                    tokenSupplier.get(), serviceData);
            connection.send(payload);
            if (resendQueue != null) {
                resendQueue.track(reportMessageId, GATEWAY_INFO_REPORT, payload,
                        System.currentTimeMillis());
            }
            log.info("gateway info report sent: eventId={} messageId={} queryMessageId={} pending={}",
                    eventId, reportMessageId, queryMessageId,
                    resendQueue == null ? 0 : resendQueue.size());
        } catch (RuntimeException | IOException e) {
            log.warn("failed to send GATEWAY_INFO_REPORT for eventId={} queryMessageId={}: {}",
                    eventId, queryMessageId, e.getMessage());
        }
    }

    /** 0x07 配置查询 -> 0x08 配置查询反馈：eventId 原样回显，messageId 作为新传输标识重新生成。 */
    private void sendGatewayConfigReport(int eventId, int queryMessageId) {
        try {
            JsonNode sample = codec.sample(GATEWAY_CONFIG_REPORT).deepCopy();
            if (sample instanceof ObjectNode) {
                ((ObjectNode) sample).put("gatewayId", config.getDeviceId());
            }
            byte[] serviceData = codec.encode(GATEWAY_CONFIG_REPORT, sample);
            int reportMessageId = nextReportMessageId(queryMessageId);
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), config.getNodeId(),
                    GATEWAY_CONFIG_REPORT, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, reportMessageId,
                    tokenSupplier.get(), serviceData);
            connection.send(payload);
            if (resendQueue != null) {
                resendQueue.track(reportMessageId, GATEWAY_CONFIG_REPORT, payload,
                        System.currentTimeMillis());
            }
            log.info("gateway config report sent: eventId={} messageId={} queryMessageId={} pending={}",
                    eventId, reportMessageId, queryMessageId,
                    resendQueue == null ? 0 : resendQueue.size());
        } catch (RuntimeException | IOException e) {
            log.warn("failed to send GATEWAY_CONFIG_REPORT for eventId={} queryMessageId={}: {}",
                    eventId, queryMessageId, e.getMessage());
        }
    }

    /** 0x09 远程配置 -> 0x0A 配置反馈：eventId 原样回显，messageId 作为新传输标识重新生成。 */
    private void sendGatewayConfigResponse(int eventId, int configMessageId) {
        try {
            JsonNode sample = codec.sample(GATEWAY_CONFIG_RESPONSE).deepCopy();
            if (sample instanceof ObjectNode) {
                ((ObjectNode) sample).put("result", 0);
                ((ObjectNode) sample).put("message", "update gateway config success");
            }
            byte[] serviceData = codec.encode(GATEWAY_CONFIG_RESPONSE, sample);
            int responseMessageId = nextReportMessageId(configMessageId);
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), config.getNodeId(),
                    GATEWAY_CONFIG_RESPONSE, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, responseMessageId,
                    tokenSupplier.get(), serviceData);
            connection.send(payload);
            if (resendQueue != null) {
                resendQueue.track(responseMessageId, GATEWAY_CONFIG_RESPONSE, payload,
                        System.currentTimeMillis());
            }
            log.info("gateway config response sent: eventId={} messageId={} configMessageId={} pending={}",
                    eventId, responseMessageId, configMessageId,
                    resendQueue == null ? 0 : resendQueue.size());
        } catch (RuntimeException | IOException e) {
            log.warn("failed to send GATEWAY_CONFIG_RESPONSE for eventId={} configMessageId={}: {}",
                    eventId, configMessageId, e.getMessage());
        }
    }

    /** 0x0B 节点配置查询 -> 0x0C 节点配置上报：eventId 原样回显，messageId 重新生成。 */
    private void sendGatewayNodeReport(int eventId, int queryMessageId) {
        try {
            JsonNode sample = GatewayVirtualProfile.nodeReport(codec,
                    GatewayVirtualProfile.nodeId(config.getNodeId()));
            byte[] serviceData = codec.encode(GATEWAY_CONFIG_NODE_REPORT, sample);
            int reportMessageId = nextReportMessageId(queryMessageId);
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), config.getNodeId(),
                    GATEWAY_CONFIG_NODE_REPORT, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, reportMessageId,
                    tokenSupplier.get(), serviceData);
            connection.send(payload);
            if (resendQueue != null) {
                resendQueue.track(reportMessageId, GATEWAY_CONFIG_NODE_REPORT, payload,
                        System.currentTimeMillis());
            }
            log.info("gateway node report sent: eventId={} messageId={} queryMessageId={} pending={}",
                    eventId, reportMessageId, queryMessageId,
                    resendQueue == null ? 0 : resendQueue.size());
        } catch (RuntimeException | IOException e) {
            log.warn("failed to send GATEWAY_CONFIG_NODE_REPORT for eventId={} queryMessageId={}: {}",
                    eventId, queryMessageId, e.getMessage());
        }
    }

    /** 0x0D 节点配置 -> 0x0E 节点配置反馈：eventId 原样回显，messageId 重新生成。 */
    private void sendGatewayNodeResponse(int eventId, int configMessageId) {
        try {
            JsonNode sample = codec.sample(GATEWAY_CONFIG_NODE_RESPONSE).deepCopy();
            if (sample instanceof ObjectNode) {
                ((ObjectNode) sample).put("result", 0);
                ((ObjectNode) sample).put("message", "update node config success");
            }
            byte[] serviceData = codec.encode(GATEWAY_CONFIG_NODE_RESPONSE, sample);
            int responseMessageId = nextReportMessageId(configMessageId);
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), config.getNodeId(),
                    GATEWAY_CONFIG_NODE_RESPONSE, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, responseMessageId,
                    tokenSupplier.get(), serviceData);
            connection.send(payload);
            if (resendQueue != null) {
                resendQueue.track(responseMessageId, GATEWAY_CONFIG_NODE_RESPONSE, payload,
                        System.currentTimeMillis());
            }
            log.info("gateway node response sent: eventId={} messageId={} configMessageId={} pending={}",
                    eventId, responseMessageId, configMessageId,
                    resendQueue == null ? 0 : resendQueue.size());
        } catch (RuntimeException | IOException e) {
            log.warn("failed to send GATEWAY_CONFIG_NODE_RESPONSE for eventId={} configMessageId={}: {}",
                    eventId, configMessageId, e.getMessage());
        }
    }

    /** 0x0F 传感器配置查询 -> 0x10 传感器配置上报：按 downlink nodeId 应答。 */
    private void sendGatewaySensorReport(int eventId, int queryMessageId, JsonNode downlink) {
        try {
            String nodeId = reportNodeId(downlink);
            JsonNode sample = GatewayVirtualProfile.sensorConfigReport(codec, nodeId);
            byte[] serviceData = codec.encode(GATEWAY_CONFIG_SENSOR_REPORT, sample);
            int reportMessageId = nextReportMessageId(queryMessageId);
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), nodeId,
                    GATEWAY_CONFIG_SENSOR_REPORT, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, reportMessageId,
                    tokenSupplier.get(), serviceData);
            connection.send(payload);
            if (resendQueue != null) {
                resendQueue.track(reportMessageId, GATEWAY_CONFIG_SENSOR_REPORT, payload,
                        System.currentTimeMillis());
            }
            log.info("gateway sensor report sent: eventId={} messageId={} queryMessageId={} pending={}",
                    eventId, reportMessageId, queryMessageId,
                    resendQueue == null ? 0 : resendQueue.size());
        } catch (RuntimeException | IOException e) {
            log.warn("failed to send GATEWAY_CONFIG_SENSOR_REPORT for eventId={} queryMessageId={}: {}",
                    eventId, queryMessageId, e.getMessage());
        }
    }

    /** 0x11 节点传感器配置 -> 0x12 节点传感器配置反馈：eventId 原样回显，messageId 重新生成。 */
    private void sendGatewaySensorResponse(int eventId, int configMessageId) {
        try {
            JsonNode sample = codec.sample(GATEWAY_CONFIG_SENSOR_RESPONSE).deepCopy();
            if (sample instanceof ObjectNode) {
                ((ObjectNode) sample).put("result", 0);
                ((ObjectNode) sample).put("message", "update sensor config success");
            }
            byte[] serviceData = codec.encode(GATEWAY_CONFIG_SENSOR_RESPONSE, sample);
            int responseMessageId = nextReportMessageId(configMessageId);
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), config.getNodeId(),
                    GATEWAY_CONFIG_SENSOR_RESPONSE, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, responseMessageId,
                    tokenSupplier.get(), serviceData);
            connection.send(payload);
            if (resendQueue != null) {
                resendQueue.track(responseMessageId, GATEWAY_CONFIG_SENSOR_RESPONSE, payload,
                        System.currentTimeMillis());
            }
            log.info("gateway sensor response sent: eventId={} messageId={} configMessageId={} pending={}",
                    eventId, responseMessageId, configMessageId,
                    resendQueue == null ? 0 : resendQueue.size());
        } catch (RuntimeException | IOException e) {
            log.warn("failed to send GATEWAY_CONFIG_SENSOR_RESPONSE for eventId={} configMessageId={}: {}",
                    eventId, configMessageId, e.getMessage());
        }
    }

    /** 0x13 控制设备配置查询 -> 0x14 控制设备配置上报：按 downlink nodeId 应答。 */
    private void sendGatewayDeviceReport(int eventId, int queryMessageId, JsonNode downlink) {
        try {
            String nodeId = reportNodeId(downlink);
            JsonNode sample = GatewayVirtualProfile.deviceConfigReport(codec, nodeId);
            byte[] serviceData = codec.encode(GATEWAY_CONFIG_DEVICE_REPORT, sample);
            int reportMessageId = nextReportMessageId(queryMessageId);
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), nodeId,
                    GATEWAY_CONFIG_DEVICE_REPORT, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, reportMessageId,
                    tokenSupplier.get(), serviceData);
            connection.send(payload);
            if (resendQueue != null) {
                resendQueue.track(reportMessageId, GATEWAY_CONFIG_DEVICE_REPORT, payload,
                        System.currentTimeMillis());
            }
            log.info("gateway device report sent: eventId={} messageId={} queryMessageId={} pending={}",
                    eventId, reportMessageId, queryMessageId,
                    resendQueue == null ? 0 : resendQueue.size());
        } catch (RuntimeException | IOException e) {
            log.warn("failed to send GATEWAY_CONFIG_DEVICE_REPORT for eventId={} queryMessageId={}: {}",
                    eventId, queryMessageId, e.getMessage());
        }
    }

    /** 0x15 控制设备配置 -> 0x16 控制设备配置反馈：eventId 原样回显，messageId 重新生成。 */
    private void sendGatewayDeviceResponse(int eventId, int configMessageId) {
        try {
            JsonNode sample = codec.sample(GATEWAY_CONFIG_DEVICE_RESPONSE).deepCopy();
            if (sample instanceof ObjectNode) {
                ((ObjectNode) sample).put("result", 0);
                ((ObjectNode) sample).put("message", "update device config success");
            }
            byte[] serviceData = codec.encode(GATEWAY_CONFIG_DEVICE_RESPONSE, sample);
            int responseMessageId = nextReportMessageId(configMessageId);
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), config.getNodeId(),
                    GATEWAY_CONFIG_DEVICE_RESPONSE, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, responseMessageId,
                    tokenSupplier.get(), serviceData);
            connection.send(payload);
            if (resendQueue != null) {
                resendQueue.track(responseMessageId, GATEWAY_CONFIG_DEVICE_RESPONSE, payload,
                        System.currentTimeMillis());
            }
            log.info("gateway device response sent: eventId={} messageId={} configMessageId={} pending={}",
                    eventId, responseMessageId, configMessageId,
                    resendQueue == null ? 0 : resendQueue.size());
        } catch (RuntimeException | IOException e) {
            log.warn("failed to send GATEWAY_CONFIG_DEVICE_RESPONSE for eventId={} configMessageId={}: {}",
                    eventId, configMessageId, e.getMessage());
        }
    }

    /** 0x17 通知传感器数据上报 -> 0x18 传感器数据上报：按 downlink nodeId 应答。 */
    private void sendSensorDataReport(int eventId, int noticeMessageId, JsonNode downlink) {
        try {
            String nodeId = reportNodeId(downlink);
            JsonNode sample = GatewayVirtualProfile.sensorDataReport(codec, nodeId);
            byte[] serviceData = codec.encode(GATEWAY_SENSOR_DATA_REPORT, sample);
            int reportMessageId = nextReportMessageId(noticeMessageId);
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), nodeId,
                    GATEWAY_SENSOR_DATA_REPORT, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, reportMessageId,
                    tokenSupplier.get(), serviceData);
            connection.send(payload);
            if (resendQueue != null) {
                resendQueue.track(reportMessageId, eventId, GATEWAY_SENSOR_DATA_REPORT, payload,
                        System.currentTimeMillis());
            }
            log.info("gateway sensor data report sent: eventId={} messageId={} noticeMessageId={} pending={}",
                    eventId, reportMessageId, noticeMessageId,
                    resendQueue == null ? 0 : resendQueue.size());
        } catch (RuntimeException | IOException e) {
            log.warn("failed to send GATEWAY_SENSOR_DATA_REPORT for eventId={} noticeMessageId={}: {}",
                    eventId, noticeMessageId, e.getMessage());
        }
    }

    /** 0x1D 设备状态查询 -> 0x1A 设备状态上报：eventId 原样回显，messageId 重新生成。 */
    private void sendDeviceStatusReport(int eventId, int queryMessageId, JsonNode downlink) {
        try {
            String nodeId = downlink == null ? null : downlink.path("nodeId").asText(null);
            if (nodeId == null || nodeId.isEmpty()) {
                nodeId = GatewayVirtualProfile.nodeId(config.getNodeId());
            }
            JsonNode report = GatewayVirtualProfile.deviceStatusReport(codec, nodeId);
            byte[] serviceData = codec.encode(GATEWAY_DEVICE_CONTROL_RESPONSE, report);
            int reportMessageId = nextReportMessageId(queryMessageId);
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), nodeId,
                    GATEWAY_DEVICE_CONTROL_RESPONSE, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, reportMessageId,
                    tokenSupplier.get(), serviceData);
            connection.send(payload);
            if (resendQueue != null) {
                resendQueue.track(reportMessageId, eventId, GATEWAY_DEVICE_CONTROL_RESPONSE, payload,
                        System.currentTimeMillis());
            }
            log.info("gateway device status report sent: eventId={} messageId={} queryMessageId={} nodeId={}",
                    eventId, reportMessageId, queryMessageId, nodeId);
        } catch (RuntimeException | IOException e) {
            log.warn("failed to send device status report for eventId={} queryMessageId={}: {}",
                    eventId, queryMessageId, e.getMessage());
        }
    }

    /** 0x19 设备控制 -> 0x1A 设备控制反馈：eventId 原样回显，messageId 重新生成。反馈含通道执行结果、设备状态（1-开；2-关）与开度。 */
    private void sendDeviceControlResponse(int eventId, int controlMessageId, JsonNode downlink) {
        if (config.getFaultControl() == FaultControlMode.NO_RESPONSE) {
            log.warn("fault injection: suppress 0x1A response for eventId={} controlMessageId={}",
                    eventId, controlMessageId);
            return;
        }
        boolean faultFail = config.getFaultControl() == FaultControlMode.FAIL;
        DeviceSimRuntime sim = GatewayVirtualProfile.boundRuntime();
        try {
            JsonNode sample = codec.sample(GATEWAY_DEVICE_CONTROL_RESPONSE).deepCopy();
            if (sample instanceof ObjectNode) {
                ObjectNode response = (ObjectNode) sample;
                String nodeId = reportNodeId(downlink);
                response.put("nodeId", nodeId);
                response.put("controlResponse", RESULT_OK);
                JsonNode devices = downlink == null ? null : downlink.path("devices");
                if (devices != null && devices.isArray() && devices.size() > 0) {
                    response.put("deviceSize", devices.size());
                    ArrayNode results = response.putArray("devices");
                    for (JsonNode device : devices) {
                        ObjectNode result = results.addObject();
                        int channel = device.path("channel").asInt(1);
                        int action = device.path("action").asInt(0);
                        int value = device.path("value").asInt(0);
                        result.put("channel", channel);
                        result.put("channelResult", faultFail ? RESULT_FAIL : RESULT_OK);
                        DeviceSimRuntime.DeviceState state =
                                sim != null && !faultFail ? sim.applyControl(nodeId, channel, action, value) : null;
                        if (state != null) {
                            DeviceSimRuntime.DeviceDef def = sim.deviceOf(nodeId, channel);
                            result.put("status", state.isOn() ? 1 : 2);
                            result.put("value", state.reportValue(def));
                        } else {
                            result.put("status", deviceStatusByAction(action));
                            result.put("value", value);
                        }
                    }
                } else {
                    response.put("deviceSize", 1);
                    JsonNode first = response.path("devices").path(0);
                    if (first instanceof ObjectNode) {
                        ((ObjectNode) first).put("channel", 1);
                        ((ObjectNode) first).put("channelResult", faultFail ? RESULT_FAIL : RESULT_OK);
                        ((ObjectNode) first).put("status", deviceStatusByAction(0));
                        ((ObjectNode) first).put("value", 0);
                    }
                }
            }
            byte[] serviceData = codec.encode(GATEWAY_DEVICE_CONTROL_RESPONSE, sample);
            int responseMessageId = nextReportMessageId(controlMessageId);
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(),
                    reportNodeId(downlink),
                    GATEWAY_DEVICE_CONTROL_RESPONSE, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, responseMessageId,
                    tokenSupplier.get(), serviceData);
            connection.send(payload);
            if (resendQueue != null) {
                resendQueue.track(responseMessageId, eventId, GATEWAY_DEVICE_CONTROL_RESPONSE, payload,
                        System.currentTimeMillis());
            }
            log.info("gateway device control response sent: eventId={} messageId={} controlMessageId={} pending={}",
                    eventId, responseMessageId, controlMessageId,
                    resendQueue == null ? 0 : resendQueue.size());
        } catch (RuntimeException | IOException e) {
            log.warn("failed to send GATEWAY_DEVICE_CONTROL_RESPONSE for eventId={} controlMessageId={}: {}",
                    eventId, controlMessageId, e.getMessage());
        }
    }

    /** 0x21 任务配置查询 -> 0x22 任务配置上报：eventId 原样回显，messageId 重新生成。 */
    private void sendTaskConfigReport(int eventId, int queryMessageId) {
        try {
            JsonNode sample = codec.sample(GATEWAY_CONFIG_TASK_REPORT).deepCopy();
            if (sample instanceof ObjectNode) {
                ObjectNode report = (ObjectNode) sample;
                String nodeId = GatewayVirtualProfile.nodeId(config.getNodeId());
                report.put("taskCount", 1);
                JsonNode firstTask = report.path("tasks").path(0);
                if (firstTask instanceof ObjectNode) {
                    ObjectNode task = (ObjectNode) firstTask;
                    task.put("taskId", 1);
                    task.put("enabled", 1);
                    task.put("triggerType", 1);
                    task.put("triggerSize", 1);
                    task.put("actionSize", 1);
                    JsonNode trigger = task.path("triggers").path(0);
                    if (trigger instanceof ObjectNode) {
                        ((ObjectNode) trigger).put("nodeId", nodeId);
                    }
                    JsonNode action = task.path("actions").path(0);
                    if (action instanceof ObjectNode) {
                        ((ObjectNode) action).put("nodeId", nodeId);
                    }
                }
            }
            byte[] serviceData = codec.encode(GATEWAY_CONFIG_TASK_REPORT, sample);
            int reportMessageId = nextReportMessageId(queryMessageId);
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), config.getNodeId(),
                    GATEWAY_CONFIG_TASK_REPORT, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, reportMessageId,
                    tokenSupplier.get(), serviceData);
            connection.send(payload);
            if (resendQueue != null) {
                resendQueue.track(reportMessageId, eventId, GATEWAY_CONFIG_TASK_REPORT, payload,
                        System.currentTimeMillis());
            }
            log.info("gateway task config report sent: eventId={} messageId={} queryMessageId={} pending={}",
                    eventId, reportMessageId, queryMessageId,
                    resendQueue == null ? 0 : resendQueue.size());
        } catch (RuntimeException | IOException e) {
            log.warn("failed to send GATEWAY_CONFIG_TASK_REPORT for eventId={} queryMessageId={}: {}",
                    eventId, queryMessageId, e.getMessage());
        }
    }

    /** 0x23 任务配置 -> 0x24 任务配置反馈：eventId 原样回显，messageId 重新生成。 */
    private void sendTaskConfigResponse(int eventId, int configMessageId) {
        try {
            JsonNode sample = codec.sample(GATEWAY_CONFIG_TASK_RESPONSE).deepCopy();
            if (sample instanceof ObjectNode) {
                ((ObjectNode) sample).put("result", 0);
                ((ObjectNode) sample).put("message", "update task config success");
            }
            byte[] serviceData = codec.encode(GATEWAY_CONFIG_TASK_RESPONSE, sample);
            int responseMessageId = nextReportMessageId(configMessageId);
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), config.getNodeId(),
                    GATEWAY_CONFIG_TASK_RESPONSE, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, responseMessageId,
                    tokenSupplier.get(), serviceData);
            connection.send(payload);
            if (resendQueue != null) {
                resendQueue.track(responseMessageId, eventId, GATEWAY_CONFIG_TASK_RESPONSE, payload,
                        System.currentTimeMillis());
            }
            log.info("gateway task config response sent: eventId={} messageId={} configMessageId={} pending={}",
                    eventId, responseMessageId, configMessageId,
                    resendQueue == null ? 0 : resendQueue.size());
        } catch (RuntimeException | IOException e) {
            log.warn("failed to send GATEWAY_CONFIG_TASK_RESPONSE for eventId={} configMessageId={}: {}",
                    eventId, configMessageId, e.getMessage());
        }
    }

    /** 0x25 任务列表下发 -> 0x26 任务列表部署反馈：eventId 原样回显，messageId 重新生成。 */
    private void sendTaskListResponse(int eventId, int deployMessageId, JsonNode downlink) {
        try {
            JsonNode sample = codec.sample(GATEWAY_CONFIG_TASK_LIST_RESPONSE).deepCopy();
            if (sample instanceof ObjectNode) {
                ObjectNode response = (ObjectNode) sample;
                JsonNode tasks = downlink == null ? null : downlink.path("tasks");
                int count = tasks != null && tasks.isArray() ? tasks.size() : 1;
                response.put("taskCount", count);
                JsonNode results = response.path("tasks");
                if (results.isArray()) {
                    for (int i = 0; i < results.size(); i++) {
                        JsonNode result = results.path(i);
                        if (result instanceof ObjectNode) {
                            ((ObjectNode) result).put("result", RESULT_OK);
                            if (tasks != null && tasks.isArray() && i < tasks.size()) {
                                ((ObjectNode) result).put("taskId", tasks.path(i).path("taskId").asInt(1));
                            }
                        }
                    }
                }
                response.put("message", "task deployed");
            }
            byte[] serviceData = codec.encode(GATEWAY_CONFIG_TASK_LIST_RESPONSE, sample);
            int responseMessageId = nextReportMessageId(deployMessageId);
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), config.getNodeId(),
                    GATEWAY_CONFIG_TASK_LIST_RESPONSE, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, responseMessageId,
                    tokenSupplier.get(), serviceData);
            connection.send(payload);
            if (resendQueue != null) {
                resendQueue.track(responseMessageId, eventId, GATEWAY_CONFIG_TASK_LIST_RESPONSE, payload,
                        System.currentTimeMillis());
            }
            log.info("gateway task list response sent: eventId={} messageId={} deployMessageId={} pending={}",
                    eventId, responseMessageId, deployMessageId,
                    resendQueue == null ? 0 : resendQueue.size());
        } catch (RuntimeException | IOException e) {
            log.warn("failed to send GATEWAY_CONFIG_TASK_LIST_RESPONSE for eventId={} deployMessageId={}: {}",
                    eventId, deployMessageId, e.getMessage());
        }
    }

    /** 0x5B 网关升级指令 -> 0x5C 升级状态：eventId 原样回显，messageId 重新生成。 */
    private void sendGatewayUpgradeStatus(int eventId, int upgradeMessageId, JsonNode downlink) {
        try {
            JsonNode sample = codec.sample(GATEWAY_UPGRADE_STATUS).deepCopy();
            if (sample instanceof ObjectNode) {
                ObjectNode status = (ObjectNode) sample;
                String id = downlink == null ? null : downlink.path("id").asText(null);
                if (id != null && !id.isEmpty()) {
                    status.put("id", id);
                }
                status.put("appType", downlink == null ? 1 : downlink.path("appType").asInt(1));
                // 91_ota 状态枚举：1 收到任务，2 获取升级包，4 升级开始，5 升级完成，3/6 失败。
                status.put("status", 5);
                status.put("percent", 100);
                String nodeId = GatewayVirtualProfile.nodeId(config.getNodeId());
                status.put("nodeId", nodeId.length() <= 11 ? nodeId : nodeId.substring(0, 11));
            }
            byte[] serviceData = codec.encode(GATEWAY_UPGRADE_STATUS, sample);
            int statusMessageId = nextReportMessageId(upgradeMessageId);
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(), config.getNodeId(),
                    GATEWAY_UPGRADE_STATUS, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, statusMessageId,
                    tokenSupplier.get(), serviceData);
            connection.send(payload);
            if (resendQueue != null) {
                resendQueue.track(statusMessageId, eventId, GATEWAY_UPGRADE_STATUS, payload,
                        System.currentTimeMillis());
            }
            log.info("gateway upgrade status sent: eventId={} messageId={} upgradeMessageId={} pending={}",
                    eventId, statusMessageId, upgradeMessageId,
                    resendQueue == null ? 0 : resendQueue.size());
        } catch (RuntimeException | IOException e) {
            log.warn("failed to send GATEWAY_UPGRADE_STATUS for eventId={} upgradeMessageId={}: {}",
                    eventId, upgradeMessageId, e.getMessage());
        }
    }

    private static int nextReportMessageId(int queryMessageId) {
        for (int i = 0; i < 10; i++) {
            int candidate = ID_RANDOM.nextInt(Integer.MAX_VALUE - 1) + 1;
            if (candidate != queryMessageId) {
                return candidate;
            }
        }
        return queryMessageId == Integer.MAX_VALUE ? 1 : queryMessageId + 1;
    }

    /** 已处理的业务下行次数（重复 eventId 不计数），供单测观察幂等效果。 */
    int getProcessedBusinessCount() {
        return processedBusinessCount;
    }

    private void handleAck(TransportMessage message) {
        byte[] data = message.getServiceData();
        if (data.length == 0) {
            log.debug("uplink ACK messageId={}", message.getMessageId());
            ackListener.onAck(message.getMessageId());
            return;
        }
        int code = data[0] & 0xFF;
        log.warn("uplink NAK messageId={} code={} ({})", message.getMessageId(), code,
                code == 1 || code == 2 ? "token invalid / not authenticated" : "unknown");
        ackListener.onNak(code);
        if (code == 1 || code == 2) {
            ackListener.onAuthRequired();
        }
    }

    private static String compact(String text) {
        return text.length() <= 240 ? text : text.substring(0, 240) + "...";
    }

    /** ACK/NAK 回调，由重发队列与状态机注入。 */
    public interface AckListener {
        void onAck(int messageId);
        void onNak(int code);
        void onAuthRequired();
    }

    private static final AckListener NOOP_LISTENER = new AckListener() {
        @Override public void onAck(int messageId) { }
        @Override public void onNak(int code) { }
        @Override public void onAuthRequired() { }
    };

    /** 0x63 远程重启回调：由应用层执行断链重连，0x63 本身没有业务上行响应。 */
    public interface RebootListener {
        void onReboot(int eventId, int messageId, JsonNode downlink);
    }

    private static final RebootListener NOOP_REBOOT_LISTENER = (eventId, messageId, downlink) -> { };
}
