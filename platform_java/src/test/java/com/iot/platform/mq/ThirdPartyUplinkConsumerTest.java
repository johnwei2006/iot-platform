package com.iot.platform.mq;

import com.fasterxml.jackson.databind.JsonNode;
import com.iot.platform.codec.config.WorkerProperties;
import com.iot.platform.model.Gateway;
import com.iot.platform.model.GatewayOnlineLog;
import com.iot.platform.repository.gateway.GatewayRepository;
import com.iot.platform.service.gateway.GatewayOnlineLogService;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** third.uplink 消费者：报文校验、事件路由（合成 0x18/0x1A）与上下线联动单测。 */
public class ThirdPartyUplinkConsumerTest {

    private UplinkProcessingService processingService;
    private GatewayOnlineLogService onlineLogService;
    private GatewayRepository gatewayRepository;
    private ThirdPartyUplinkConsumer consumer;

    @BeforeEach
    public void setUp() {
        processingService = mock(UplinkProcessingService.class);
        onlineLogService = mock(GatewayOnlineLogService.class);
        gatewayRepository = mock(GatewayRepository.class);
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(16);
        executor.initialize();
        consumer = new ThirdPartyUplinkConsumer(processingService, onlineLogService,
                gatewayRepository, executor, new WorkerProperties());
    }

    private ThirdUplinkMessage parse(String json) throws IOException {
        return consumer.parse(json.getBytes(StandardCharsets.UTF_8));
    }

    private Message message(String json) {
        return new Message(json.getBytes(StandardCharsets.UTF_8), new MessageProperties());
    }

    @Test
    public void readingEventDispatchesSynthetic0x18() throws Exception {
        long ts = System.currentTimeMillis();
        ThirdUplinkMessage payload = parse("{\"gatewayCode\":\"TPMQTT001\",\"vendorCode\":\"VENDOR_X\"," +
                "\"eventType\":\"READING\",\"ts\":" + ts + ",\"nodeCode\":\"tp0261216001\"," +
                "\"readings\":[{\"channel\":1,\"value\":25.6},{\"channel\":2,\"value\":60.1}]}");

        consumer.handle(payload);

        org.mockito.ArgumentCaptor<UplinkMessage> captor =
                org.mockito.ArgumentCaptor.forClass(UplinkMessage.class);
        verify(processingService).process(captor.capture());
        UplinkMessage up = captor.getValue();
        assertEquals(24, up.getServiceType());
        assertEquals("TPMQTT001", up.getGatewayId());
        assertEquals("tp0261216001", up.getNodeId());
        assertEquals("THIRD_PARTY", up.getProtocolName());
        assertEquals("OK", up.getDecodeStatus());
        assertEquals(ts, up.getTimestamp());
        JsonNode decoded = up.getServiceDataDecoded();
        assertEquals("tp0261216001", decoded.path("nodeId").asText());
        assertEquals(ts, decoded.path("collectTime").asLong());
        assertEquals(2, decoded.path("sensorSize").asInt());
        assertEquals(25.6, decoded.path("sensors").get(0).path("sensorValue").asDouble(), 1e-9);
        assertEquals(0, decoded.path("sensors").get(0).path("channelResult").asInt());
    }

    @Test
    public void feedbackEventDispatchesSynthetic0x1AWithEventId() throws Exception {
        ThirdUplinkMessage payload = parse("{\"gatewayCode\":\"TPMQTT001\",\"vendorCode\":\"VENDOR_X\"," +
                "\"eventType\":\"FEEDBACK\",\"nodeCode\":\"tp0261216001\"," +
                "\"feedback\":{\"eventId\":123456,\"channel\":1,\"channelResult\":1,\"status\":1,\"value\":100}}");

        consumer.handle(payload);

        org.mockito.ArgumentCaptor<UplinkMessage> captor =
                org.mockito.ArgumentCaptor.forClass(UplinkMessage.class);
        verify(processingService).process(captor.capture());
        UplinkMessage up = captor.getValue();
        assertEquals(26, up.getServiceType());
        assertEquals(123456, up.getEventId());
        assertEquals(1, up.getServiceDataDecoded().path("devices").get(0).path("channelResult").asInt());
    }

    @Test
    public void feedbackWithoutEventIdFallsBackToDeviceMatching() throws Exception {
        ThirdUplinkMessage payload = parse("{\"gatewayCode\":\"TPMQTT001\",\"eventType\":\"FEEDBACK\"," +
                "\"feedback\":{\"deviceCode\":\"tp226121600101\",\"nodeCode\":\"tp0261216001\"," +
                "\"channel\":1,\"channelResult\":1}}");
        consumer.handle(payload);
        org.mockito.ArgumentCaptor<UplinkMessage> captor =
                org.mockito.ArgumentCaptor.forClass(UplinkMessage.class);
        verify(processingService).process(captor.capture());
        UplinkMessage up = captor.getValue();
        assertEquals(26, up.getServiceType());
        assertEquals(0, up.getEventId());
        assertEquals("tp0261216001", up.getServiceDataDecoded().path("nodeId").asText());
    }

    @Test
    public void onlineEventMarksGatewayOnlineAndRecordsLog() throws Exception {
        Gateway gateway = new Gateway();
        gateway.setDeviceId("TPMQTT001");
        when(gatewayRepository.findByDeviceId("TPMQTT001")).thenReturn(Optional.of(gateway));

        consumer.handle(parse("{\"gatewayCode\":\"TPMQTT001\",\"eventType\":\"ONLINE\",\"ts\":1797577000000}"));

        verify(onlineLogService).record(any(GatewayOnlineLog.class));
        assertEquals("ONLINE", gateway.getStatus());
        assertNotNull(gateway.getLastSeen());
        verify(gatewayRepository).save(gateway);
    }

    @Test
    public void onlineEventWithoutGatewayRecordSkipsStatusUpdate() throws Exception {
        when(gatewayRepository.findByDeviceId("TPMQTT999")).thenReturn(Optional.empty());

        consumer.handle(parse("{\"gatewayCode\":\"TPMQTT999\",\"eventType\":\"ONLINE\"}"));

        verify(onlineLogService).record(any(GatewayOnlineLog.class));
        verify(gatewayRepository, never()).save(any(Gateway.class));
    }

    @Test
    public void offlineEventRecordsLogOnly() throws Exception {
        consumer.handle(parse("{\"gatewayCode\":\"TPMQTT001\",\"eventType\":\"OFFLINE\"}"));

        org.mockito.ArgumentCaptor<GatewayOnlineLog> captor =
                org.mockito.ArgumentCaptor.forClass(GatewayOnlineLog.class);
        verify(onlineLogService).record(captor.capture());
        assertEquals("OFFLINE", captor.getValue().getEventType());
        verify(processingService, never()).process(any(UplinkMessage.class));
    }

    @Test
    public void missingGatewayCodeIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> parse("{\"eventType\":\"ONLINE\"}"));
    }

    @Test
    public void unknownEventTypeIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> parse(
                "{\"gatewayCode\":\"TPMQTT001\",\"eventType\":\"PING\"}"));
    }

    @Test
    public void readingWithoutReadingsIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> parse(
                "{\"gatewayCode\":\"TPMQTT001\",\"eventType\":\"READING\",\"nodeCode\":\"tp01\"}"));
    }

    @Test
    public void readingWithoutNodeCodeFailsInHandle() throws Exception {
        ThirdUplinkMessage payload = parse(
                "{\"gatewayCode\":\"TPMQTT001\",\"eventType\":\"READING\",\"readings\":[{\"channel\":1,\"value\":1}]}");
        assertThrows(IllegalArgumentException.class, () -> consumer.handle(payload));
        verify(processingService, never()).process(any(UplinkMessage.class));
    }

    @Test
    public void rabbitListenerAcksAfterProcessing() throws Exception {
        Channel channel = mock(Channel.class);
        consumer.onThirdUplink(message(
                "{\"gatewayCode\":\"TPMQTT001\",\"vendorCode\":\"VENDOR_X\",\"eventType\":\"READING\"," +
                        "\"nodeCode\":\"tp0261216001\",\"readings\":[{\"channel\":1,\"value\":25.6}]}"), channel);
        verify(channel).basicAck(0L, false);
        assertTrue(true);
    }
}
