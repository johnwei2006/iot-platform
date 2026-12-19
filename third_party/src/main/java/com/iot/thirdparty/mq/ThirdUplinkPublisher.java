package com.iot.thirdparty.mq;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.thirdparty.config.ThirdPartyProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * third.uplink 发布器：统一上行出口（READING/FEEDBACK/ONLINE/OFFLINE）。
 * 发布失败只记录日志——MQTT 消息已 ACK 前完成转换，失败进日志与（M2）原始报文留痕，不回灌。
 */
@Component
public class ThirdUplinkPublisher {

    private static final Logger log = LoggerFactory.getLogger(ThirdUplinkPublisher.class);

    private final RabbitTemplate rabbitTemplate;
    private final ThirdPartyProperties properties;
    private final ObjectMapper mapper = new ObjectMapper();

    public ThirdUplinkPublisher(RabbitTemplate rabbitTemplate, ThirdPartyProperties properties) {
        this.rabbitTemplate = rabbitTemplate;
        this.properties = properties;
    }

    public void publish(ThirdUplinkMessage message) {
        try {
            byte[] body = mapper.writeValueAsBytes(message);
            rabbitTemplate.convertAndSend(properties.getMq().getExchange(),
                    properties.getMq().getUplinkRoutingKey(), body);
            if (log.isDebugEnabled()) {
                log.debug("third uplink published: gateway={} eventType={} node={} bytes={}",
                        message.getGatewayCode(), message.getEventType(),
                        message.getNodeCode(), body.length);
            }
        } catch (Exception e) {
            log.error("third uplink publish failed: gateway={} eventType={} reason={}",
                    message.getGatewayCode(), message.getEventType(), e.getMessage());
        }
    }
}
