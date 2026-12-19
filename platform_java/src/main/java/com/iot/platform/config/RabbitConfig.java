package com.iot.platform.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 声明平台所需的 MQ 资源（dtm 合并后平台直接对接 ProxyTcp）：
 * - proxy.uplink：消费 ProxyTcp 的上行数据（原由 dtm 声明，参数保持一致：durable + 死信）
 * - proxy.downlink：发布下行指令给 ProxyTcp（ProxyTcp 侧也会声明，参数一致）
 * - iot.dlx / iot.dlq：死信
 */
@Configuration
public class RabbitConfig {

    private static final Logger log = LoggerFactory.getLogger(RabbitConfig.class);

    private static final String DLX = "iot.dlx";
    private static final String DLQ = "iot.dlq";

    @Value("${app.mq.exchange}")
    private String exchange;
    @Value("${app.mq.proxy-uplink}")
    private String proxyUplink;
    @Value("${app.mq.proxy-downlink}")
    private String proxyDownlink;
    @Value("${app.mq.proxy-connection}")
    private String proxyConnection;
    @Value("${app.mq.third-uplink}")
    private String thirdUplink;
    @Value("${app.mq.third-downlink}")
    private String thirdDownlink;

    @Bean
    public TopicExchange iotExchange() {
        return new TopicExchange(exchange, true, false);
    }

    @Bean
    public TopicExchange deadLetterExchange() {
        return new TopicExchange(DLX, true, false);
    }

    private Queue durableWithDlq(String name) {
        return QueueBuilder.durable(name)
                .withArgument("x-dead-letter-exchange", DLX)
                .withArgument("x-dead-letter-routing-key", DLQ)
                .build();
    }

    @Bean
    public Queue proxyUplinkQueue() {
        return durableWithDlq(proxyUplink);
    }

    @Bean
    public Queue proxyDownlinkQueue() {
        return durableWithDlq(proxyDownlink);
    }

    @Bean
    public Queue proxyConnectionQueue() {
        return durableWithDlq(proxyConnection);
    }

    @Bean
    public Queue thirdUplinkQueue() {
        return durableWithDlq(thirdUplink);
    }

    @Bean
    public Queue thirdDownlinkQueue() {
        return durableWithDlq(thirdDownlink);
    }

    @Bean
    public Queue deadLetterQueue() {
        return new Queue(DLQ, true);
    }

    @Bean
    public Binding bindProxyUplink() {
        return new Binding(proxyUplink, Binding.DestinationType.QUEUE, exchange, proxyUplink, null);
    }

    @Bean
    public Binding bindProxyDownlink() {
        return new Binding(proxyDownlink, Binding.DestinationType.QUEUE, exchange, proxyDownlink, null);
    }

    @Bean
    public Binding bindProxyConnection() {
        return new Binding(proxyConnection, Binding.DestinationType.QUEUE, exchange, proxyConnection, null);
    }

    @Bean
    public Binding bindThirdUplink() {
        return new Binding(thirdUplink, Binding.DestinationType.QUEUE, exchange, thirdUplink, null);
    }

    @Bean
    public Binding bindThirdDownlink() {
        return new Binding(thirdDownlink, Binding.DestinationType.QUEUE, exchange, thirdDownlink, null);
    }

    @Bean
    public Binding bindDeadLetter() {
        return new Binding(DLQ, Binding.DestinationType.QUEUE, DLX, DLQ, null);
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMandatory(true);
        template.setConfirmCallback((correlation, ack, cause) -> {
            if (!ack) {
                log.error("publisher nack: id={} cause={}",
                        correlation == null ? "-" : correlation.getId(), cause);
            }
        });
        // ReturnsCallback：mandatory 模式下消息不可路由时触发
        template.setReturnsCallback(returned ->
                log.error("unroutable message: exchange={} routingKey={} reply={} {}",
                        returned.getExchange(), returned.getRoutingKey(),
                        returned.getReplyCode(), returned.getReplyText()));
        return template;
    }
}
