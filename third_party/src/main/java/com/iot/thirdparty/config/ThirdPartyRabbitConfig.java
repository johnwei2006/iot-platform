package com.iot.thirdparty.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 声明 third_party 消费需要的 third.downlink 队列（与 platform_java 声明一致，幂等）。 */
@Configuration
public class ThirdPartyRabbitConfig {

    @Value("${thirdparty.mq.exchange}")
    private String exchange;
    @Value("${thirdparty.mq.downlink-queue}")
    private String downlinkQueue;

    @Bean
    public TopicExchange thirdIotExchange() {
        return new TopicExchange(exchange, true, false);
    }

    @Bean
    public Queue thirdDownlinkQueue() {
        return QueueBuilder.durable(downlinkQueue)
                .withArgument("x-dead-letter-exchange", "iot.dlx")
                .withArgument("x-dead-letter-routing-key", "iot.dlq")
                .build();
    }

    @Bean
    public Binding thirdDownlinkBinding() {
        return new Binding(downlinkQueue, Binding.DestinationType.QUEUE, exchange, downlinkQueue, null);
    }
}
