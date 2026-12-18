package com.proxy.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Collections;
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
import com.proxy.model.DownlinkTransportMessage;
import com.proxy.model.Message;
import com.proxy.model.MessageHeader;
import com.proxy.model.UplinkTransportMessage;
import com.proxy.netty.ChannelRegistry;
import com.proxy.persistence.GatewayInfoService;
import com.proxy.persistence.DownlinkMessageService;
import com.proxy.persistence.UplinkMessageService;
import com.proxy.persistence.model.GatewayInfo;
import com.proxy.persistence.model.UplinkMessage;
import com.proxy.transport.TransportDownlinkProcessor;
import com.proxy.transport.TransportUplinkProcessor;
import com.proxy.utils.ByteUtil;
import com.proxy.utils.MD5Util;
import com.proxy.utils.TimeToLiveHandler;

/**
 * 上行幂等与一致性单元测试：不依赖真实 MQ/DB，解码、认证、下行 ACK 与 MQ 全部 mock。
 * 验证 PENDING -> PUBLISHED 状态机、原子去重、失败释放、PENDING 补偿和安全时序。
 */
public class TransportUplinkProcessorDedupTest {

    private static final String GATEWAY_ID = "30261203001";
    private static final String UPLINK_EXCHANGE = "iot.exchange";
    private static final String UPLINK_ROUTING_KEY = "proxy.uplink";

    private TransportUplinkProcessor processor;
    private UplinkMessageService uplinkMessageService;
    private RabbitTemplate rabbitTemplate;
    private GatewayAuthService gatewayAuthService;
    private ChannelRegistry channelRegistry;
    private GatewayInfoService gatewayInfoService;
    private DownlinkMessageService downlinkMessageService;
    private TransportDownlinkProcessor transportDownlinkProcessor;
    private TimeToLiveHandler timeToLiveHandler;
    private UplinkTransportMessage decoded;
    private byte[] rawPayload;
    private Set<String> claimedKeys;

    @BeforeEach
    public void setUp() throws Exception {
        processor = new TransportUplinkProcessor();
        uplinkMessageService = mock(UplinkMessageService.class);
        rabbitTemplate = mock(RabbitTemplate.class);
        gatewayAuthService = mock(GatewayAuthService.class);
        channelRegistry = mock(ChannelRegistry.class);
        gatewayInfoService = mock(GatewayInfoService.class);
        downlinkMessageService = mock(DownlinkMessageService.class);
        transportDownlinkProcessor = mock(TransportDownlinkProcessor.class);
        timeToLiveHandler = mock(TimeToLiveHandler.class);

        Environment environment = mock(Environment.class);
        when(environment.getProperty(Constants.SERVICEPROXY)).thenReturn("mock-proxy");

        decoded = new UplinkTransportMessage();
        decoded.setGatewayId(GATEWAY_ID);
        decoded.setNodeId("node01");
        decoded.setServiceType(1);
        decoded.setMessageCreationTime(new Date());
        decoded.setHeader(new MessageHeader());

        MessageCodeHandler messageCodeHandler = mock(MessageCodeHandler.class);
        when(messageCodeHandler.decodeUplinkRawMessage(any(MessageHeader.class), any(byte[].class)))
                .thenAnswer(invocation -> decoded);

        when(gatewayAuthService.validateToken(any(), any(), any(), anyInt())).thenReturn(true);
        when(timeToLiveHandler.hasExpired(any(CommonTransportMessage.class))).thenReturn(false);

        claimedKeys = new HashSet<>();
        when(uplinkMessageService.tryClaimUplinkMessage(any(UplinkMessage.class)))
                .thenAnswer(invocation -> {
                    UplinkMessage saved = invocation.getArgument(0, UplinkMessage.class);
                    if (saved.getDedupKey() == null) {
                        saved.setDedupKey(UplinkMessage.buildDedupKey(
                                saved.getGatewayId(), saved.getEventId(), saved.getMessageId()));
                    }
                    return claimedKeys.add(saved.getDedupKey());
                });
        when(uplinkMessageService.markUplinkMessagePublished(anyString())).thenReturn(true);
        doAnswer(invocation -> {
            claimedKeys.remove(invocation.getArgument(0, String.class));
            return 1;
        }).when(uplinkMessageService).deleteUplinkMessageByDedupKey(anyString());
        when(uplinkMessageService.queryPendingUplinkMessages()).thenReturn(Collections.emptyList());

        setField(processor, "environment", environment);
        setField(processor, "transportDownlinkProcessor", transportDownlinkProcessor);
        setField(processor, "messageCodeHandler", messageCodeHandler);
        setField(processor, "timeToLiveHandler", timeToLiveHandler);
        setField(processor, "gatewayInfoService", gatewayInfoService);
        setField(processor, "gatewayAuthService", gatewayAuthService);
        setField(processor, "downlinkMessageService", downlinkMessageService);
        setField(processor, "uplinkMessageService", uplinkMessageService);
        setField(processor, "rabbitTemplate", rabbitTemplate);
        setField(processor, "channelRegistry", channelRegistry);

        rawPayload = buildValidPayload();
    }

    @Test
    public void sameEventIdDifferentMessageIdsForwardedOnce() {
        processUplink(1001, 5001);
        processUplink(1002, 5001);

        verifyForwardedTimes(1);
        verify(uplinkMessageService, times(2)).tryClaimUplinkMessage(any(UplinkMessage.class));
        verify(uplinkMessageService, times(1)).markUplinkMessagePublished(GATEWAY_ID + "|E:5001");

        ArgumentCaptor<UplinkMessage> captor = ArgumentCaptor.forClass(UplinkMessage.class);
        verify(uplinkMessageService, times(2)).tryClaimUplinkMessage(captor.capture());
        UplinkMessage firstClaim = captor.getAllValues().get(0);
        assertEquals(5001L, firstClaim.getEventId());
        assertEquals(1001L, firstClaim.getMessageId());
        assertEquals(GATEWAY_ID + "|E:5001", firstClaim.getDedupKey());
        assertEquals(UplinkMessage.PUBLISH_STATUS_PENDING, firstClaim.getPublishStatus());
    }

    @Test
    public void differentEventIdsSameMessageIdForwardedEachTime() {
        processUplink(1001, 5001);
        processUplink(1001, 5002);

        verifyForwardedTimes(2);
        verify(uplinkMessageService, times(2)).tryClaimUplinkMessage(any(UplinkMessage.class));
        verify(uplinkMessageService, times(2)).markUplinkMessagePublished(anyString());
    }

    @Test
    public void zeroEventIdFallsBackToMessageIdDedup() {
        processUplink(1001, 0);
        processUplink(1001, 0);

        verifyForwardedTimes(1);
        verify(uplinkMessageService, times(1)).markUplinkMessagePublished(GATEWAY_ID + "|M:1001");
    }

    @Test
    public void mqPublishFailureReleasesClaimAndAllowsReprocess() {
        doThrow(new RuntimeException("mq down")).when(rabbitTemplate).convertAndSend(
                eq(UPLINK_EXCHANGE), eq(UPLINK_ROUTING_KEY), any(byte[].class), any(MessagePostProcessor.class));

        processUplink(1001, 5001);

        verifyForwardedTimes(1);
        verify(uplinkMessageService).deleteUplinkMessageByDedupKey(GATEWAY_ID + "|E:5001");
        verify(uplinkMessageService, never()).markUplinkMessagePublished(anyString());

        doNothing().when(rabbitTemplate).convertAndSend(
                eq(UPLINK_EXCHANGE), eq(UPLINK_ROUTING_KEY), any(byte[].class), any(MessagePostProcessor.class));
        processUplink(1001, 5001);

        verifyForwardedTimes(2);
        verify(uplinkMessageService, times(2)).tryClaimUplinkMessage(any(UplinkMessage.class));
        verify(uplinkMessageService, times(1)).markUplinkMessagePublished(GATEWAY_ID + "|E:5001");
    }

    @Test
    public void publishedConfirmationFailureKeepsClaimForRetry() {
        when(uplinkMessageService.markUplinkMessagePublished(anyString())).thenReturn(false);

        processUplink(1001, 5001);

        verifyForwardedTimes(1);
        verify(uplinkMessageService, never()).deleteUplinkMessageByDedupKey(anyString());
    }

    @Test
    public void pendingClaimIsCompensated() {
        UplinkMessage pending = new UplinkMessage();
        pending.setGatewayId(GATEWAY_ID);
        pending.setEventId(5001);
        pending.setDedupKey(GATEWAY_ID + "|E:5001");
        pending.setPublishStatus(UplinkMessage.PUBLISH_STATUS_PENDING);
        pending.setServiceRequestJson("{\"gatewayId\":\"30261203001\",\"eventId\":5001}");
        when(uplinkMessageService.queryPendingUplinkMessages()).thenReturn(Collections.singletonList(pending));

        processor.retryPendingUplinkMessages();

        verifyForwardedTimes(1);
        verify(uplinkMessageService).markUplinkMessagePublished(GATEWAY_ID + "|E:5001");
    }

    @Test
    public void invalidTokenRejectedBeforeStateChangesAndNakSent() {
        when(gatewayAuthService.validateToken(any(), any(), any(), anyInt())).thenReturn(false);
        when(gatewayAuthService.hasActiveSession(anyString())).thenReturn(true);

        processUplink(1001, 5001);

        verify(gatewayAuthService, never()).recordConnection(anyString(), anyString(), anyInt());
        verify(channelRegistry, never()).bindGateway(anyString(), anyString(), anyInt());
        verify(gatewayInfoService, never()).updateGatewayStatus(any(GatewayInfo.class));
        verify(uplinkMessageService, never()).tryClaimUplinkMessage(any(UplinkMessage.class));
        verify(rabbitTemplate, never()).convertAndSend(
                eq(UPLINK_EXCHANGE), eq(UPLINK_ROUTING_KEY), any(byte[].class), any(MessagePostProcessor.class));
        verify(transportDownlinkProcessor, times(1)).process(any(DownlinkTransportMessage.class));
    }

    @Test
    public void invalidAckTokenDoesNotSendNak() {
        decoded.setServiceType(Constants.SERVICETYPE_ACK);
        when(gatewayAuthService.validateToken(any(), any(), any(), anyInt())).thenReturn(false);

        processUplink(1001, 5001);

        verify(transportDownlinkProcessor, never()).process(any(DownlinkTransportMessage.class));
        verify(downlinkMessageService, never()).deleteDownlinkMessageByMessageId(anyString(), anyLong());
        verify(uplinkMessageService, never()).tryClaimUplinkMessage(any(UplinkMessage.class));
    }

    /**
     * TTL 拦截已在 3b025c4（Cat1 上行优化）中故意停用：过期报文仍走正常
     * claim + 发布链路，避免 Cat1 弱网下误丢消息。本用例固化该行为。
     */
    @Test
    public void expiredTtlStillProcessedWhenTtlCheckDisabled() {
        when(timeToLiveHandler.hasExpired(any(CommonTransportMessage.class))).thenReturn(true);

        processUplink(1001, 5001);

        verify(uplinkMessageService, times(1)).tryClaimUplinkMessage(any(UplinkMessage.class));
        verify(rabbitTemplate, times(1)).convertAndSend(
                eq(UPLINK_EXCHANGE), eq(UPLINK_ROUTING_KEY), any(byte[].class), any(MessagePostProcessor.class));
        verify(transportDownlinkProcessor, times(1)).process(any(DownlinkTransportMessage.class));
    }

    @Test
    public void ackDeleteFailureIsContained() {
        decoded.setServiceType(Constants.SERVICETYPE_ACK);
        when(downlinkMessageService.deleteDownlinkMessageByMessageId(anyString(), anyLong()))
                .thenThrow(new RuntimeException("db down"));

        processUplink(1001, 5001);

        verify(downlinkMessageService).deleteDownlinkMessageByMessageId(GATEWAY_ID, 1001L);
        verify(uplinkMessageService, never()).tryClaimUplinkMessage(any(UplinkMessage.class));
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

    private void verifyForwardedTimes(int expected) {
        verify(rabbitTemplate, times(expected)).convertAndSend(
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
