package com.iot.thirdparty.mq;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.thirdparty.config.ThirdPartyProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** third.uplink 发布器：契约 JSON 结构与路由键校验。 */
public class ThirdUplinkPublisherTest {

    private RabbitTemplate rabbitTemplate;
    private ThirdUplinkPublisher publisher;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    public void setUp() {
        rabbitTemplate = mock(RabbitTemplate.class);
        publisher = new ThirdUplinkPublisher(rabbitTemplate, new ThirdPartyProperties());
    }

    @Test
    public void publishesJsonWithExchangeAndRoutingKey() throws Exception {
        ThirdUplinkMessage message = new ThirdUplinkMessage();
        message.setGatewayCode("TPMQTT001");
        message.setVendorCode("VENDOR_X");
        message.setEventType(ThirdUplinkMessage.EVENT_READING);
        message.setTs(1797577000000L);
        message.setNodeCode("tp0261216001");
        message.setReadings(List.of(new ThirdUplinkMessage.Reading(1, "tp126121600101", 25.6)));

        publisher.publish(message);

        ArgumentCaptor<byte[]> captor = ArgumentCaptor.forClass(byte[].class);
        verify(rabbitTemplate).convertAndSend(eq("iot.exchange"), eq("third.uplink"), captor.capture());
        JsonNode json = mapper.readTree(captor.getValue());
        assertEquals("TPMQTT001", json.path("gatewayCode").asText());
        assertEquals("READING", json.path("eventType").asText());
        assertEquals(1, json.path("readings").get(0).path("channel").asInt());
        assertEquals(25.6, json.path("readings").get(0).path("value").asDouble(), 1e-9);
    }

    @Test
    public void publishFailureDoesNotThrow() {
        org.mockito.Mockito.doThrow(new RuntimeException("broker down"))
                .when(rabbitTemplate).convertAndSend(any(String.class), any(String.class), any(Object.class));

        ThirdUplinkMessage message = new ThirdUplinkMessage();
        message.setGatewayCode("TPMQTT001");
        message.setEventType(ThirdUplinkMessage.EVENT_ONLINE);

        publisher.publish(message);
    }
}
