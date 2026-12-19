package com.iot.thirdparty.mq;

import com.iot.thirdparty.control.ControlExecutionService;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

import java.io.IOException;

/** third.downlink 消费者：手动 ACK；执行失败 nack 进 DLQ，由平台 PENDING/TIMEOUT 兜底。 */
@Component
public class ThirdDownlinkConsumer {

    private static final Logger log = LoggerFactory.getLogger(ThirdDownlinkConsumer.class);

    private final ControlExecutionService executionService;

    public ThirdDownlinkConsumer(ControlExecutionService executionService) {
        this.executionService = executionService;
    }

    @RabbitListener(queues = "${thirdparty.mq.downlink-queue}")
    public void onMessage(ThirdDownlinkMessage message, Channel channel,
                          @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) {
        try {
            executionService.execute(message);
            channel.basicAck(deliveryTag, false);
        } catch (Exception e) {
            log.error("third downlink handling failed: vendor={} eventId={} reason={}",
                    message == null ? "-" : message.getVendorCode(),
                    message == null ? 0 : message.getEventId(), e.getMessage(), e);
            try {
                channel.basicNack(deliveryTag, false, false);
            } catch (IOException nackError) {
                log.error("third downlink nack failed: tag={} reason={}", deliveryTag, nackError.getMessage());
            }
        }
    }
}
