package com.iot.platform.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.iot.platform.codec.config.ExecutorConfig;
import com.iot.platform.codec.config.WorkerProperties;
import com.iot.platform.codec.mq.AckConsumerSupport;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.model.Gateway;
import com.iot.platform.model.GatewayOnlineLog;
import com.iot.platform.repository.gateway.GatewayRepository;
import com.iot.platform.service.control.ControlExecutionService;
import com.iot.platform.service.gateway.GatewayOnlineLogService;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;

/**
 * 第三方厂商上行消费入口：third.uplink（third_party 发布）-> 统一上行处理管线。
 *
 * <p>处理策略（见 third_party/DESIGN.md §4.1）：第三方数据不另起一套入库/状态/告警逻辑，
 * 而是合成为内置协议报文后交给 {@link UplinkProcessingService}，与 ProxyTcp 链路完全同构：
 * <ul>
 *   <li>READING  -> 合成 0x18 报文（TDengine 入库、节点/传感器在线、Redis 快照、告警评估）；</li>
 *   <li>FEEDBACK -> 合成 0x1A 报文（按 eventId 迁移 ControlLog 终态）；</li>
 *   <li>ONLINE   -> 网关上下线日志 + iot_gateway 置 ONLINE/刷新 last_seen；</li>
 *   <li>OFFLINE  -> 网关上下线日志（联动 iot_gateway 置 OFFLINE）。</li>
 * </ul>
 * 报文解析失败或事件非法时 nack 进 DLQ；业务管线异常同样进 DLQ（与 ProxyUplinkConsumer 一致）。
 */
@Component
public class ThirdPartyUplinkConsumer extends AckConsumerSupport {

    private static final Logger log = LoggerFactory.getLogger(ThirdPartyUplinkConsumer.class);
    private static final String PROTOCOL_NAME = "THIRD_PARTY";

    private final ObjectMapper mapper = new ObjectMapper();
    private final UplinkProcessingService processingService;
    private final GatewayOnlineLogService onlineLogService;
    private final GatewayRepository gatewayRepository;

    @Autowired
    public ThirdPartyUplinkConsumer(UplinkProcessingService processingService,
                                    GatewayOnlineLogService onlineLogService,
                                    GatewayRepository gatewayRepository,
                                    @Qualifier(ExecutorConfig.UPLINK_WORKER_EXECUTOR) ThreadPoolTaskExecutor executor,
                                    WorkerProperties properties) {
        super(executor, properties);
        this.processingService = processingService;
        this.onlineLogService = onlineLogService;
        this.gatewayRepository = gatewayRepository;
    }

    @RabbitListener(queues = "${app.mq.third-uplink}")
    public void onThirdUplink(Message message, Channel channel) throws IOException {
        execute(message, channel, () -> {
            ThirdUplinkMessage payload = parse(message.getBody());
            handle(payload);
            return payload;
        }, "third-uplink");
    }

    /** JSON -> DTO；gatewayCode/eventType 缺失或非法时抛 IllegalArgumentException 进 DLQ。 */
    ThirdUplinkMessage parse(byte[] body) throws IOException {
        ThirdUplinkMessage payload = mapper.readValue(body, ThirdUplinkMessage.class);
        if (payload == null || isBlank(payload.getGatewayCode())) {
            throw new IllegalArgumentException("gatewayCode is required");
        }
        String eventType = payload.getEventType() == null ? "" : payload.getEventType().trim();
        payload.setEventType(eventType);
        if (!ThirdUplinkMessage.EVENT_READING.equals(eventType)
                && !ThirdUplinkMessage.EVENT_FEEDBACK.equals(eventType)
                && !ThirdUplinkMessage.EVENT_ONLINE.equals(eventType)
                && !ThirdUplinkMessage.EVENT_OFFLINE.equals(eventType)) {
            throw new IllegalArgumentException("eventType must be READING/FEEDBACK/ONLINE/OFFLINE: " + eventType);
        }
        if (ThirdUplinkMessage.EVENT_READING.equals(eventType)
                && (payload.getReadings() == null || payload.getReadings().isEmpty())) {
            throw new IllegalArgumentException("readings is required for READING event");
        }
        // 厂商（及时雨/慧尔）报文没有 eventId：允许 deviceCode+channelResult 走 0x1A 的设备+通道回退匹配
        if (ThirdUplinkMessage.EVENT_FEEDBACK.equals(eventType) && payload.getFeedback() == null) {
            throw new IllegalArgumentException("feedback is required for FEEDBACK event");
        }
        return payload;
    }

    void handle(ThirdUplinkMessage payload) {
        String eventType = payload.getEventType();
        log.info("third uplink: gateway={} vendor={} eventType={} node={} ts={}",
                payload.getGatewayCode(), payload.getVendorCode(), eventType,
                payload.getNodeCode(), payload.getTs());
        switch (eventType) {
            case ThirdUplinkMessage.EVENT_READING:
                dispatchReading(payload);
                break;
            case ThirdUplinkMessage.EVENT_FEEDBACK:
                dispatchFeedback(payload);
                break;
            case ThirdUplinkMessage.EVENT_ONLINE:
                recordConnection(payload, GatewayOnlineLog.EVENT_ONLINE);
                markGatewayOnline(payload.getGatewayCode());
                break;
            case ThirdUplinkMessage.EVENT_OFFLINE:
                recordConnection(payload, GatewayOnlineLog.EVENT_OFFLINE);
                break;
            default:
                throw new IllegalArgumentException("unsupported eventType: " + eventType);
        }
    }

    /** READING -> 合成 0x18：管线负责 TDengine、在线状态、Redis 快照与告警评估。 */
    private void dispatchReading(ThirdUplinkMessage payload) {
        String nodeCode = payload.getNodeCode() == null ? "" : payload.getNodeCode().trim();
        if (nodeCode.isEmpty()) {
            throw new IllegalArgumentException("nodeCode is required for READING event");
        }
        long ts = payload.getTs() > 0 ? payload.getTs() : System.currentTimeMillis();
        ObjectNode decoded = JsonNodeFactory.instance.objectNode();
        decoded.put("nodeId", nodeCode);
        decoded.put("collectTime", ts);
        decoded.put("collectResponse", 0);
        List<ThirdUplinkMessage.Reading> readings = payload.getReadings();
        decoded.put("sensorSize", readings.size());
        var sensors = decoded.putArray("sensors");
        for (ThirdUplinkMessage.Reading reading : readings) {
            ObjectNode sensor = sensors.addObject();
            sensor.put("channel", reading.getChannel());
            sensor.put("channelResult", 0);
            sensor.put("sensorValue", reading.getValue());
        }
        processingService.process(synthetic(ServiceType.GATEWAY_SENSOR_DATA_REPORT, payload, decoded, 0));
    }

    /** FEEDBACK -> 合成 0x1A：按 eventId 迁移 ControlLog 终态（1=成功，语义对齐内置反馈）。 */
    private void dispatchFeedback(ThirdUplinkMessage payload) {
        ThirdUplinkMessage.Feedback feedback = payload.getFeedback();
        String nodeCode = (feedback.getNodeCode() != null && !feedback.getNodeCode().trim().isEmpty())
                ? feedback.getNodeCode().trim()
                : (payload.getNodeCode() == null ? "" : payload.getNodeCode().trim());
        ObjectNode decoded = JsonNodeFactory.instance.objectNode();
        if (!nodeCode.isEmpty()) {
            decoded.put("nodeId", nodeCode);
        }
        int channelResult = feedback.getChannelResult() == null
                ? ControlExecutionService.FEEDBACK_OK : feedback.getChannelResult();
        decoded.put("controlResponse", channelResult);
        var devices = decoded.putArray("devices");
        ObjectNode device = devices.addObject();
        device.put("channel", feedback.getChannel() == null ? 0 : feedback.getChannel());
        device.put("channelResult", channelResult);
        if (feedback.getStatus() != null) {
            device.put("status", feedback.getStatus());
        }
        if (feedback.getValue() != null) {
            device.put("value", feedback.getValue());
        }
        processingService.process(synthetic(ServiceType.GATEWAY_DEVICE_CONTROL_RESPONSE, payload, decoded,
                feedback.getEventId()));
    }

    private UplinkMessage synthetic(ServiceType serviceType, ThirdUplinkMessage payload, ObjectNode decoded,
                                    int eventId) {
        UplinkMessage up = new UplinkMessage();
        up.setGatewayId(payload.getGatewayCode());
        up.setNodeId(payload.getNodeCode());
        up.setServiceType(serviceType.getCode());
        up.setServiceVersion(1);
        up.setEventId(eventId);
        up.setProtocolName(PROTOCOL_NAME);
        up.setTransactionType(serviceType.getTransactionType());
        up.setDecodeStatus("OK");
        up.setTimestamp(payload.getTs() > 0 ? payload.getTs() : System.currentTimeMillis());
        up.setServiceDataDecoded(decoded);
        return up;
    }

    private void recordConnection(ThirdUplinkMessage payload, String eventType) {
        GatewayOnlineLog entry = new GatewayOnlineLog();
        entry.setGatewayCode(payload.getGatewayCode());
        entry.setEventType(eventType);
        entry.setConnectType(PROTOCOL_NAME);
        long ts = payload.getTs() > 0 ? payload.getTs() : System.currentTimeMillis();
        entry.setEventTime(new Date(ts));
        onlineLogService.record(entry);
    }

    /** ONLINE 事件联动：网关存在时置 ONLINE 并刷新 last_seen；不存在则告警（避免拼错编码时静默建档）。 */
    private void markGatewayOnline(String gatewayCode) {
        Gateway gateway = gatewayRepository.findByDeviceId(gatewayCode).orElse(null);
        if (gateway == null) {
            log.warn("third gateway online skipped, gateway record not found: {}", gatewayCode);
            return;
        }
        gateway.setStatus("ONLINE");
        Date now = new Date();
        gateway.setLastSeen(now);
        gateway.setUpdatedAt(now);
        gatewayRepository.save(gateway);
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
