package com.iot.platform.service.gateway;

import com.iot.platform.mq.DownlinkMessage;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.model.Gateway;
import com.iot.platform.repository.gateway.GatewayRepository;
import com.iot.platform.service.converter.ProcessResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Date;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 0x04 时间同步申请处理：回 0x03（同 eventId、6 个 u8 字段）并刷新 lastTimeSyncAt。 */
public class GatewayTimeSyncRequestProtocolServiceTest {

    private static final ZonedDateTime FIXED_TIME =
            ZonedDateTime.of(2026, 12, 4, 10, 20, 30, 0, ZoneId.of("Asia/Shanghai"));

    private GatewayTimeSyncResponseProtocolService responseService;
    private GatewayRepository gatewayRepository;
    private GatewayTimeSyncRequestProtocolService service;

    @BeforeEach
    public void setUp() {
        responseService = mock(GatewayTimeSyncResponseProtocolService.class);
        gatewayRepository = mock(GatewayRepository.class);
        Clock clock = Clock.fixed(FIXED_TIME.toInstant(), FIXED_TIME.getZone());
        service = new GatewayTimeSyncRequestProtocolService(responseService, gatewayRepository, clock);
    }

    private UplinkMessage uplink(String deviceId, int eventId) {
        UplinkMessage message = new UplinkMessage();
        message.setGatewayId(deviceId);
        message.setServiceType(4);
        message.setEventId(eventId);
        return message;
    }

    @Test
    public void respondsTimeSyncWithSameEventIdAndMessageIdZero() {
        Gateway gateway = new Gateway();
        gateway.setDeviceId("GW0001");
        when(gatewayRepository.findByDeviceId("GW0001")).thenReturn(Optional.of(gateway));

        ProcessResult result = service.process(uplink("GW0001", 12345));

        assertEquals(ProcessResult.STATUS_OK, result.getStatus());
        ArgumentCaptor<DownlinkMessage> captor = ArgumentCaptor.forClass(DownlinkMessage.class);
        verify(responseService).process(captor.capture());
        DownlinkMessage downlink = captor.getValue();
        assertEquals("GW0001", downlink.getGatewayId());
        // 业务关联键：0x03 回显 0x04 的同一 eventId
        assertEquals(12345, downlink.getEventId());
        // 传输层 messageId 由 ProxyTcp 分配，平台侧保持 0
        assertEquals(0, downlink.getMessageId());
    }

    @Test
    public void sixU8TimeFieldsFollowFirmwareYearConvention() {
        Gateway gateway = new Gateway();
        gateway.setDeviceId("GW0001");
        when(gatewayRepository.findByDeviceId("GW0001")).thenReturn(Optional.of(gateway));

        service.process(uplink("GW0001", 1));

        ArgumentCaptor<DownlinkMessage> captor = ArgumentCaptor.forClass(DownlinkMessage.class);
        verify(responseService).process(captor.capture());
        assertNotNull(captor.getValue().getServiceDataDecoded());
        var decoded = captor.getValue().getServiceDataDecoded();
        // year 为两位（2026 -> 26），网关按 20YY 解读，与 0x06 rtcTime 解码约定一致
        assertEquals(26, decoded.get("year").asInt());
        assertEquals(12, decoded.get("month").asInt());
        assertEquals(4, decoded.get("date").asInt());
        assertEquals(10, decoded.get("hour").asInt());
        assertEquals(20, decoded.get("minute").asInt());
        assertEquals(30, decoded.get("second").asInt());
    }

    @Test
    public void refreshesLastTimeSyncAtOnGatewayRecord() {
        Gateway gateway = new Gateway();
        gateway.setDeviceId("GW0001");
        when(gatewayRepository.findByDeviceId("GW0001")).thenReturn(Optional.of(gateway));

        service.process(uplink("GW0001", 7));

        assertEquals(Date.from(FIXED_TIME.toInstant()), gateway.getLastTimeSyncAt());
        assertNotNull(gateway.getUpdatedAt());
        verify(gatewayRepository).save(gateway);
    }

    @Test
    public void missingGatewayRecordStillRespondsButWarns() {
        when(gatewayRepository.findByDeviceId("GWX")).thenReturn(Optional.empty());

        service.process(uplink("GWX", 9));

        ArgumentCaptor<DownlinkMessage> captor = ArgumentCaptor.forClass(DownlinkMessage.class);
        verify(responseService).process(captor.capture());
        assertEquals(9, captor.getValue().getEventId());
        verify(gatewayRepository, never()).save(any(Gateway.class));
    }

    @Test
    public void nullOrEmptyDeviceIdIsSkipped() {
        assertEquals(ProcessResult.STATUS_SKIPPED, service.process(null).getStatus());
        assertEquals(ProcessResult.STATUS_SKIPPED, service.process(uplink("", 1)).getStatus());
    }

    @Test
    public void downlinkFailurePropagatesForDispatcherDegradation() {
        when(gatewayRepository.findByDeviceId("GW0001")).thenReturn(Optional.empty());
        doThrow(new IllegalStateException("mq down")).when(responseService).process(any(DownlinkMessage.class));

        // BusinessDispatcherHandler 捕获该异常并降级，不影响上行 ACK 与 MQ 重试
        assertThrows(IllegalStateException.class, () -> service.process(uplink("GW0001", 11)));
    }
}
