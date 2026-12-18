package com.iot.platform.mq;

import com.iot.platform.model.GatewayOnlineLog;
import com.iot.platform.service.gateway.GatewayOnlineLogService;
import com.rabbitmq.client.Channel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** proxy.connection 事件解析、落库委托与 ACK/NAK 行为单测。 */
public class GatewayConnectionEventConsumerTest {

    private GatewayOnlineLogService onlineLogService;
    private GatewayConnectionEventConsumer consumer;

    @BeforeEach
    public void setUp() {
        onlineLogService = mock(GatewayOnlineLogService.class);
        consumer = new GatewayConnectionEventConsumer(onlineLogService);
    }

    private Message message(String json) {
        return new Message(json.getBytes(StandardCharsets.UTF_8), new MessageProperties());
    }

    @Test
    public void onlineEventIsRecordedAndAcked() throws Exception {
        GatewayOnlineLog entry = consumer.parse(("{\"gatewayId\":\"GW0001\",\"ip\":\"127.0.0.1\",\"port\":50001," +
                "\"eventType\":\"ONLINE\",\"connectType\":\"RECONNECT\",\"eventTime\":" + System.currentTimeMillis()
                + "}").getBytes(StandardCharsets.UTF_8));
        assertEquals("GW0001", entry.getGatewayCode());
        assertEquals(GatewayOnlineLog.EVENT_ONLINE, entry.getEventType());
        assertEquals(GatewayOnlineLog.CONNECT_RECONNECT, entry.getConnectType());
        assertEquals("127.0.0.1", entry.getIp());
        assertEquals(Integer.valueOf(50001), entry.getPort());
        assertNotNull(entry.getEventTime());

        Channel channel = mock(Channel.class);
        consumer.onConnectionEvent(message(
                "{\"gatewayId\":\"GW0001\",\"eventType\":\"ONLINE\",\"connectType\":\"RECONNECT\"}"), channel);

        verify(onlineLogService).record(any(GatewayOnlineLog.class));
        verify(channel).basicAck(0L, false);
    }

    @Test
    public void offlineEventWithoutOptionalFieldsDefaults() throws Exception {
        GatewayOnlineLog entry = consumer.parse(
                "{\"gatewayId\":\"GW0001\",\"eventType\":\"OFFLINE\"}".getBytes(StandardCharsets.UTF_8));

        assertEquals(GatewayOnlineLog.EVENT_OFFLINE, entry.getEventType());
        assertNull(entry.getConnectType());
        assertNull(entry.getIp());
        assertNull(entry.getPort());
        assertNull(entry.getEventTime(), "eventTime 缺失时由 service 层补当前时间");
    }

    @Test
    public void legacyDeviceIdKeyStillConsumedDuringDeployWindow() throws Exception {
        GatewayOnlineLog entry = consumer.parse(
                "{\"deviceId\":\"GW0001\",\"eventType\":\"ONLINE\"}".getBytes(StandardCharsets.UTF_8));
        assertEquals("GW0001", entry.getGatewayCode(), "旧 deviceId key 应通过回退读取兼容");
    }

    @Test
    public void invalidEventIsNackedToDlqWithoutRecording() throws Exception {
        Channel channel = mock(Channel.class);

        consumer.onConnectionEvent(message("{\"eventType\":\"ONLINE\"}"), channel);
        consumer.onConnectionEvent(message("{\"gatewayId\":\"GW\",\"eventType\":\"WHATEVER\"}"), channel);
        consumer.onConnectionEvent(message("not-json"), channel);

        verifyNoInteractions(onlineLogService);
        verify(channel, org.mockito.Mockito.times(3)).basicNack(anyLong(), anyBoolean(), eq(false));
        verify(channel, org.mockito.Mockito.never()).basicAck(anyLong(), anyBoolean());
    }

    @Test
    public void recordFailureIsNackedToDlq() throws Exception {
        Channel channel = mock(Channel.class);
        doThrow(new RuntimeException("db down")).when(onlineLogService).record(any(GatewayOnlineLog.class));

        consumer.onConnectionEvent(message("{\"gatewayId\":\"GW0001\",\"eventType\":\"OFFLINE\"}"), channel);

        verify(channel).basicNack(0L, false, false);
        verify(channel, org.mockito.Mockito.never()).basicAck(anyLong(), anyBoolean());
    }
}
