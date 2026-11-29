package com.iot.platform.codec.mq;

import com.iot.platform.codec.config.WorkerProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 发布器：发送后等待 broker publisher confirm，confirm ACK 才返回成功。
 * 下行指令发给 ProxyTcp 时用它保证「至少一次」，未确认即视为失败并由调用方处理。
 */
@Component
public class ConfirmMessagePublisher {

    private static final Logger log = LoggerFactory.getLogger(ConfirmMessagePublisher.class);

    private final RabbitTemplate rabbitTemplate;
    private final WorkerProperties properties;

    @Autowired
    public ConfirmMessagePublisher(RabbitTemplate rabbitTemplate, WorkerProperties properties) {
        this.rabbitTemplate = rabbitTemplate;
        this.properties = properties;
    }

    public void publish(String exchange, String routingKey, Message message) {
        CorrelationData correlation = new CorrelationData(UUID.randomUUID().toString());
        rabbitTemplate.send(exchange, routingKey, message, correlation);
        try {
            CorrelationData.Confirm confirm = correlation.getFuture()
                    .get(properties.getConfirmTimeoutMs(), TimeUnit.MILLISECONDS);
            if (confirm == null || !confirm.isAck()) {
                throw new AmqpException("publisher confirm nack: "
                        + (confirm == null ? "no confirm" : confirm.getReason()));
            }
            if (correlation.getReturned() != null) {
                throw new AmqpException("unroutable message: exchange=" + correlation.getReturned().getExchange()
                        + " routingKey=" + correlation.getReturned().getRoutingKey()
                        + " reply=" + correlation.getReturned().getReplyText());
            }
            log.debug("published {} bytes to {}/{} (confirm={})", message.getBody().length,
                    exchange, routingKey, correlation.getId());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AmqpException("interrupted while waiting publisher confirm", e);
        } catch (TimeoutException e) {
            throw new AmqpException("publisher confirm timeout after "
                    + properties.getConfirmTimeoutMs() + "ms", e);
        } catch (ExecutionException e) {
            throw new AmqpException("publisher confirm failed: " + e.getCause(), e.getCause());
        }
    }
}
