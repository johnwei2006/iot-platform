package com.iot.platform.service.downlink;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.codec.config.MqConstants;
import com.iot.platform.codec.mq.ConfirmMessagePublisher;
import com.iot.platform.codec.service.DownlinkEncodeService;
import com.iot.platform.mq.DownlinkMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Base64;

/**
 * 下行步骤 3（原 DownlinkPublishHandler 与 dtm DownlinkService 合并）：
 * 进程内把 serviceDataDecoded 编码为二进制，直接发布到 ProxyTcp 消费的 proxy.downlink，等待 publisher confirm。
 *
 * <p>编码 / 序列化 / 发布确认任一失败：先把原始指令送 DLQ 留痕，再向上抛出，
 * 调用方据此把控制记录标记为 FAILED（与原下行链路失败即报错的行为一致）。
 */
@Component
@Order(4)
public class ProxyDownlinkPublisher implements DownlinkHandler {

    private static final Logger log = LoggerFactory.getLogger(ProxyDownlinkPublisher.class);

    private final ConfirmMessagePublisher publisher;
    private final DownlinkEncodeService encodeService;
    private final ObjectMapper objectMapper;
    private final String exchange;
    private final String routingKey;

    @Autowired
    public ProxyDownlinkPublisher(ConfirmMessagePublisher publisher,
                                  DownlinkEncodeService encodeService,
                                  ObjectMapper objectMapper,
                                  @Value("${app.mq.exchange}") String exchange,
                                  @Value("${app.mq.proxy-downlink}") String routingKey) {
        this.publisher = publisher;
        this.encodeService = encodeService;
        this.objectMapper = objectMapper;
        this.exchange = exchange;
        this.routingKey = routingKey;
    }

    @Override
    public String name() {
        return "downlinkPublish";
    }

    @Override
    public void handle(DownlinkMessage message) {
        if (ThirdDownlinkPublisher.isThirdTarget(message)) {
            return;
        }
        byte[] rawBody = null;
        try {
            rawBody = objectMapper.writeValueAsBytes(message);
            DownlinkMessage outbound = encodeService.encode(message);
            byte[] body = objectMapper.writeValueAsBytes(outbound);
            MessageProperties props = new MessageProperties();
            props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
            publisher.publish(exchange, routingKey, new Message(body, props));
            logDownlink(outbound, body.length, message.getServiceDataDecoded());
        } catch (RuntimeException e) {
            log.error("failed to send downlink: device={} node={} serviceType={} serviceVersion={} "
                            + "messageId={} eventId={} exchange={} routingKey={}",
                    text(message.getGatewayId()), text(message.getNodeId()), message.getServiceType(),
                    message.getServiceVersion(), message.getMessageId(), message.getEventId(), exchange, routingKey, e);
            deadLetter(rawBody, message);
            throw e instanceof DownlinkPublishException ? e : new DownlinkPublishException(
                    "downlink to device " + message.getGatewayId() + " failed: " + e.getMessage(), e);
        } catch (Exception e) {
            log.error("failed to serialize downlink: device={} node={} serviceType={} serviceVersion={} "
                            + "messageId={} eventId={}",
                    text(message.getGatewayId()), text(message.getNodeId()), message.getServiceType(),
                    message.getServiceVersion(), message.getMessageId(), message.getEventId(), e);
            deadLetter(rawBody, message);
            throw new DownlinkPublishException(
                    "serialize downlink to device " + message.getGatewayId() + " failed: " + e.getMessage(), e);
        }
    }

    /** 平台侧出口日志对齐 ProxyTcp 的报文字段；Message size 为 MQ JSON 信封长度。 */
    private void logDownlink(DownlinkMessage message, int envelopeSize, JsonNode decoded) {
        if (!log.isInfoEnabled()) {
            return;
        }
        log.info("Sent downlink to platform MQ\n"
                        + "Device  Id      : {}\n"
                        + "Node    Id      : {}\n"
                        + "Service type    : {}\n"
                        + "Service version : {}\n"
                        + "Message Id      : {}\n"
                        + "Event   Id      : {}\n"
                        + "Message size    : {}\n"
                        + "ServiceData size: {}\n"
                        + "ServiceData     : {}\n"
                        + "Exchange        : {}\n"
                        + "Routing key     : {}",
                text(message.getGatewayId()), text(message.getNodeId()), message.getServiceType(),
                message.getServiceVersion(), message.getMessageId(), message.getEventId(), envelopeSize,
                serviceDataSize(message.getServiceData()), abbreviate(message.getServiceData(), 256),
                exchange, routingKey);
        if (log.isDebugEnabled()) {
            log.debug("downlink decoded fields: {}", abbreviate(decoded, 2048));
        }
    }

    /** 失败指令送 DLQ 留痕；DLQ 自身失败只记录，不掩盖原始错误。 */
    private void deadLetter(byte[] rawBody, DownlinkMessage message) {
        if (rawBody == null) {
            return;
        }
        try {
            MessageProperties props = new MessageProperties();
            props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
            publisher.publish(MqConstants.DLX, MqConstants.DLQ, new Message(rawBody, props));
        } catch (RuntimeException dlqError) {
            log.error("failed to dead-letter downlink: device={} serviceType={} messageId={}: {}",
                    text(message.getGatewayId()), message.getServiceType(), message.getMessageId(),
                    dlqError.getMessage());
        }
    }

    private static int serviceDataSize(String base64) {
        if (base64 == null || base64.isEmpty()) {
            return 0;
        }
        try {
            return Base64.getDecoder().decode(base64).length;
        } catch (IllegalArgumentException e) {
            return -1;
        }
    }

    private static String text(String value) {
        return value == null || value.isEmpty() ? "-" : value;
    }

    private static String abbreviate(JsonNode node, int max) {
        return abbreviate(node == null || node.isNull() ? null : node.toString(), max);
    }

    private static String abbreviate(String value, int max) {
        if (value == null) {
            return "-";
        }
        if (value.length() <= max) {
            return value;
        }
        return value.substring(0, max) + "...(" + value.length() + " chars)";
    }

    /** 下行发布失败（编码、序列化或 broker 未确认）。 */
    public static class DownlinkPublishException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public DownlinkPublishException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
