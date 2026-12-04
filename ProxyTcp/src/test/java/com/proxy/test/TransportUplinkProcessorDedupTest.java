package com.proxy.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.core.env.Environment;

import com.proxy.app.Constants;
import com.proxy.auth.GatewayAuthService;
import com.proxy.codec.MessageCodeHandler;
import com.proxy.model.CommonTransportMessage;
import com.proxy.model.Message;
import com.proxy.model.MessageHeader;
import com.proxy.model.UplinkTransportMessage;
import com.proxy.netty.ChannelRegistry;
import com.proxy.persistence.DeviceInfoService;
import com.proxy.persistence.DownlinkMessageService;
import com.proxy.persistence.UplinkMessageService;
import com.proxy.persistence.model.UplinkMessage;
import com.proxy.transport.TransportDownlinkProcessor;
import com.proxy.transport.TransportUplinkProcessor;
import com.proxy.utils.ByteUtil;
import com.proxy.utils.MD5Util;
import com.proxy.utils.TimeToLiveHandler;

/**
 * 上行幂等单元测试：不依赖真实 MQ/DB，解码、认证、下行 ACK 与 MQ 全部 mock。
 * 通过 RabbitTemplate 的调用次数验证“转发一次”的业务语义。
 */
public class TransportUplinkProcessorDedupTest {

    private static final String DEVICE_ID = "30261203001";
    private static final String UPLINK_EXCHANGE = "iot.exchange";
    private static final String UPLINK_ROUTING_KEY = "proxy.uplink";

    private TransportUplinkProcessor processor;
    private UplinkMessageService uplinkMessageService;
    private RabbitTemplate rabbitTemplate;
    private UplinkTransportMessage decoded;
    private byte[] rawPayload;

    @BeforeEach
    public void setUp() throws Exception {
        processor = new TransportUplinkProcessor();
        uplinkMessageService = mock(UplinkMessageService.class);
        rabbitTemplate = mock(RabbitTemplate.class);

        Environment environment = mock(Environment.class);
        when(environment.getProperty(Constants.SERVICEPROXY)).thenReturn("mock-proxy");

        decoded = new UplinkTransportMessage();
        decoded.setDeviceId(DEVICE_ID);
        decoded.setNodeId("node01");
        decoded.setServiceType(1);
        decoded.setMessageCreationTime(new Date());
        decoded.setHeader(new MessageHeader());

        MessageCodeHandler messageCodeHandler = mock(MessageCodeHandler.class);
        when(messageCodeHandler.decodeUplinkRawMessage(any(MessageHeader.class), any(byte[].class)))
                .thenAnswer(invocation -> decoded);

        GatewayAuthService gatewayAuthService = mock(GatewayAuthService.class);
        when(gatewayAuthService.validateToken(any(), any(), any(), anyInt())).thenReturn(true);

        TimeToLiveHandler timeToLiveHandler = mock(TimeToLiveHandler.class);
        when(timeToLiveHandler.hasExpired(any(CommonTransportMessage.class))).thenReturn(false);

        // 模拟存储：eventId>0 按 eventId 去重，否则按 messageId 去重，与被测代码的查询语义一致
        Set<String> seenEventIds = new HashSet<>();
        Set<String> seenMessageIds = new HashSet<>();
        when(uplinkMessageService.getUplinkMessageByEventId(anyString(), anyLong()))
                .thenAnswer(invocation -> {
                    String key = invocation.getArgument(0, String.class) + ":" + invocation.getArgument(1, Long.class);
                    return seenEventIds.contains(key) ? new UplinkMessage() : null;
                });
        when(uplinkMessageService.getUplinkMessageById(anyString(), anyLong()))
                .thenAnswer(invocation -> {
                    String key = invocation.getArgument(0, String.class) + ":" + invocation.getArgument(1, Long.class);
                    return seenMessageIds.contains(key) ? new UplinkMessage() : null;
                });
        doAnswer(invocation -> {
            UplinkMessage saved = invocation.getArgument(0, UplinkMessage.class);
            seenEventIds.add(saved.getDeviceId() + ":" + saved.getEventId());
            seenMessageIds.add(saved.getDeviceId() + ":" + saved.getMessageId());
            return 1;
        }).when(uplinkMessageService).saveUplinkMessage(any(UplinkMessage.class));

        setField(processor, "environment", environment);
        setField(processor, "transportDownlinkProcessor", mock(TransportDownlinkProcessor.class));
        setField(processor, "messageCodeHandler", messageCodeHandler);
        setField(processor, "timeToLiveHandler", timeToLiveHandler);
        setField(processor, "deviceInfoService", mock(DeviceInfoService.class));
        setField(processor, "gatewayAuthService", gatewayAuthService);
        setField(processor, "downlinkMessageService", mock(DownlinkMessageService.class));
        setField(processor, "uplinkMessageService", uplinkMessageService);
        setField(processor, "rabbitTemplate", rabbitTemplate);
        setField(processor, "channelRegistry", mock(ChannelRegistry.class));

        rawPayload = buildValidPayload();
    }

    @Test
    public void sameEventIdDifferentMessageIdsForwardedOnce() {
        processUplink(1001, 5001);
        processUplink(1002, 5001);

        verifyForwardedTimes(1);
        verify(uplinkMessageService, times(1)).saveUplinkMessage(any(UplinkMessage.class));
        verify(uplinkMessageService, times(2)).getUplinkMessageByEventId(DEVICE_ID, 5001L);
        verify(uplinkMessageService, never()).getUplinkMessageById(anyString(), anyLong());

        ArgumentCaptor<UplinkMessage> captor = ArgumentCaptor.forClass(UplinkMessage.class);
        verify(uplinkMessageService).saveUplinkMessage(captor.capture());
        assertEquals(5001L, captor.getValue().getEventId(), "持久化的记录应保存 eventId");
        assertEquals(1001L, captor.getValue().getMessageId(), "持久化的记录仍应保存 messageId");
    }

    @Test
    public void differentEventIdsSameMessageIdForwardedEachTime() {
        processUplink(1001, 5001);
        processUplink(1001, 5002);

        verifyForwardedTimes(2);
        verify(uplinkMessageService, times(2)).saveUplinkMessage(any(UplinkMessage.class));
        verify(uplinkMessageService, never()).getUplinkMessageById(anyString(), anyLong());
    }

    @Test
    public void zeroEventIdFallsBackToMessageIdDedup() {
        processUplink(1001, 0);
        processUplink(1001, 0);

        verifyForwardedTimes(1);
        verify(uplinkMessageService, times(1)).saveUplinkMessage(any(UplinkMessage.class));
        verify(uplinkMessageService, times(2)).getUplinkMessageById(DEVICE_ID, 1001L);
        verify(uplinkMessageService, never()).getUplinkMessageByEventId(anyString(), anyLong());
    }

    private void processUplink(int messageId, int eventId) {
        decoded.setMessageId(messageId);
        decoded.setEventId(eventId);
        Message raw = new Message();
        raw.setPayload(rawPayload);
        raw.setIp("127.0.0.1");
        raw.setPort(12345);
        processor.process(raw);
    }

    private void verifyForwardedTimes(int times) {
        verify(rabbitTemplate, times(times)).convertAndSend(
                eq(UPLINK_EXCHANGE), eq(UPLINK_ROUTING_KEY), any(byte[].class), any(MessagePostProcessor.class));
    }

    /** 构造满足长度与 XOR 校验的传输帧，解码结果由 mock 的 MessageCodeHandler 提供。 */
    private static byte[] buildValidPayload() {
        byte[] payload = new byte[4 + CommonTransportMessage.TRANSPORT_PART_FIX_LENGTH + 1];
        System.arraycopy(ByteUtil.short2BigByte2Array(CommonTransportMessage.TRANSPORT_PART_FIX_LENGTH),
                0, payload, 2, 2);
        payload[payload.length - 1] = MD5Util.calculate_checksum(Arrays.copyOf(payload, payload.length - 1));
        return payload;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
