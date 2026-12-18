package com.iot.platform.mq;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.model.GatewayOnlineLog;
import com.iot.platform.service.gateway.GatewayOnlineLogService;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Date;

/**
 * 网关 TCP 连接事件消费入口：proxy.connection（ProxyTcp 发布）-> iot_gateway_online_log。
 *
 * <p>事件为低频 JSON：{"deviceId","ip","port","eventType":"ONLINE|OFFLINE","connectType","eventTime"}。
 * 解析/校验失败或落库异常时 nack（不重入队）进 DLQ，与上行关键失败的处理一致；
 * 单条历史事件丢失可接受，不影响网关收发主链路。
 */
@Component
public class GatewayConnectionEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(GatewayConnectionEventConsumer.class);

    private final GatewayOnlineLogService onlineLogService;
    private final ObjectMapper mapper = new ObjectMapper();

    public GatewayConnectionEventConsumer(GatewayOnlineLogService onlineLogService) {
        this.onlineLogService = onlineLogService;
    }

    @RabbitListener(queues = "${app.mq.proxy-connection}")
    public void onConnectionEvent(Message message, Channel channel) throws IOException {
        long tag = message.getMessageProperties().getDeliveryTag();
        try {
            GatewayOnlineLog entry = parse(message.getBody());
            onlineLogService.record(entry);
            channel.basicAck(tag, false);
        } catch (IllegalArgumentException e) {
            log.error("invalid connection event, send to DLQ: body={} reason={}",
                    new String(message.getBody(), StandardCharsets.UTF_8), e.getMessage());
            channel.basicNack(tag, false, false);
        } catch (Exception e) {
            log.error("failed to record connection event, send to DLQ: {}", e.getMessage(), e);
            channel.basicNack(tag, false, false);
        }
    }

    /** JSON -> GatewayOnlineLog；gatewayId（兼容别名 deviceId）/eventType 缺失或非法时抛 IllegalArgumentException。 */
    GatewayOnlineLog parse(byte[] body) throws IOException {
        JsonNode node = mapper.readTree(body);
        if (node == null || node.isMissingNode()) {
            throw new IllegalArgumentException("empty connection event body");
        }
        // ProxyTcp 已统一 wire key 为 gatewayId；deviceId 为部署窗口兼容别名
        String deviceId = node.path("gatewayId").asText("");
        if (deviceId.isEmpty()) {
            deviceId = node.path("deviceId").asText("");
        }
        deviceId = deviceId.trim();
        String eventType = node.path("eventType").asText("").trim();
        if (deviceId.isEmpty()) {
            throw new IllegalArgumentException("gatewayId is required");
        }
        if (!GatewayOnlineLog.EVENT_ONLINE.equals(eventType)
                && !GatewayOnlineLog.EVENT_OFFLINE.equals(eventType)) {
            throw new IllegalArgumentException("eventType must be ONLINE or OFFLINE: " + eventType);
        }
        GatewayOnlineLog entry = new GatewayOnlineLog();
        entry.setGatewayCode(deviceId);
        entry.setEventType(eventType);
        String connectType = node.path("connectType").asText("").trim();
        if (!connectType.isEmpty()) {
            entry.setConnectType(connectType);
        }
        String ip = node.path("ip").asText("").trim();
        if (!ip.isEmpty()) {
            entry.setIp(ip);
        }
        JsonNode port = node.path("port");
        if (port.isInt()) {
            entry.setPort(port.asInt());
        }
        JsonNode eventTime = node.path("eventTime");
        if (eventTime.isNumber()) {
            entry.setEventTime(new Date(eventTime.asLong()));
        }
        return entry;
    }
}
