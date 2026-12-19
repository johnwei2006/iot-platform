package com.iot.platform.service.downlink;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.codec.config.MqConstants;
import com.iot.platform.codec.mq.ConfirmMessagePublisher;
import com.iot.platform.mq.DownlinkMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 下行步骤 3：第三方虚拟网关控制指令出口。
 *
 * <p>仅处理 targetKind=THIRD_* 的指令，按 DESIGN.md §4.2 契约发布到 third.downlink；
 * 内置指令由 {@link ProxyDownlinkPublisher} 处理。发布失败同样送 DLQ 并向上抛出，
 * 由 ControlExecutionService 落 FAILED。</p>
 */
@Component
@Order(3)
public class ThirdDownlinkPublisher implements DownlinkHandler {

    private static final Logger log = LoggerFactory.getLogger(ThirdDownlinkPublisher.class);

    private final ConfirmMessagePublisher publisher;
    private final ObjectMapper objectMapper;
    private final String exchange;
    private final String routingKey;

    @Autowired
    public ThirdDownlinkPublisher(ConfirmMessagePublisher publisher,
                                  ObjectMapper objectMapper,
                                  @Value("${app.mq.exchange}") String exchange,
                                  @Value("${app.mq.third-downlink}") String routingKey) {
        this.publisher = publisher;
        this.objectMapper = objectMapper;
        this.exchange = exchange;
        this.routingKey = routingKey;
    }

    @Override
    public String name() {
        return "thirdDownlinkPublish";
    }

    /** 是否第三方目标；ProxyDownlinkPublisher 用它跳过内置编码链路。 */
    public static boolean isThirdTarget(DownlinkMessage message) {
        if (message == null || message.getTargetKind() == null) {
            return false;
        }
        return message.getTargetKind().startsWith("THIRD_");
    }

    @Override
    public void handle(DownlinkMessage message) {
        if (!isThirdTarget(message)) {
            return;
        }
        byte[] rawBody = null;
        try {
            rawBody = objectMapper.writeValueAsBytes(message);
            Map<String, Object> payload = contract(message);
            byte[] body = objectMapper.writeValueAsBytes(payload);
            MessageProperties props = new MessageProperties();
            props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
            publisher.publish(exchange, routingKey, new Message(body, props));
            log.info("Sent third-party downlink\n"
                            + "Vendor          : {}\n"
                            + "Gateway         : {}\n"
                            + "Node            : {}\n"
                            + "Device          : {}\n"
                            + "External device : {}\n"
                            + "Action          : {}\n"
                            + "Event   Id      : {}\n"
                            + "Exchange        : {}\n"
                            + "Routing key     : {}",
                    message.getVendorCode(), message.getGatewayCode(), message.getNodeId(),
                    message.getDeviceCode(), message.getExternalDeviceId(), message.getAction(),
                    message.getEventId(), exchange, routingKey);
        } catch (Exception e) {
            log.error("failed to send third downlink: vendor={} gateway={} eventId={} reason={}",
                    message.getVendorCode(), message.getGatewayCode(), message.getEventId(), e.getMessage(), e);
            deadLetter(rawBody);
            throw new RuntimeException("third downlink to " + message.getGatewayCode() + " failed: "
                    + e.getMessage(), e);
        }
    }

    private Map<String, Object> contract(DownlinkMessage message) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("vendorCode", message.getVendorCode());
        payload.put("eventId", message.getEventId());
        payload.put("gatewayCode", message.getGatewayCode() == null ? message.getGatewayId() : message.getGatewayCode());
        payload.put("nodeCode", message.getNodeId());
        payload.put("deviceCode", message.getDeviceCode());
        payload.put("externalDeviceId", message.getExternalDeviceId());
        payload.put("channel", message.getChannel());
        payload.put("action", message.getAction());
        payload.put("value", message.getValue());
        payload.put("createdBy", message.getCreatedBy());
        payload.put("timeoutSeconds", message.getTimeoutSeconds());
        return payload;
    }

    private void deadLetter(byte[] rawBody) {
        if (rawBody == null) {
            return;
        }
        try {
            MessageProperties props = new MessageProperties();
            props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
            publisher.publish(MqConstants.DLX, MqConstants.DLQ, new Message(rawBody, props));
        } catch (RuntimeException e) {
            log.error("failed to dead-letter third downlink: {}", e.getMessage());
        }
    }
}
