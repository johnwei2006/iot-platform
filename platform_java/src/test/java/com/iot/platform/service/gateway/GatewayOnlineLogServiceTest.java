package com.iot.platform.service.gateway;

import com.iot.platform.model.Gateway;
import com.iot.platform.model.GatewayOnlineLog;
import com.iot.platform.repository.gateway.GatewayOnlineLogRepository;
import com.iot.platform.repository.gateway.GatewayRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 上下线历史落库与 OFFLINE 状态联动单测。 */
public class GatewayOnlineLogServiceTest {

    private GatewayOnlineLogRepository logRepository;
    private GatewayRepository gatewayRepository;
    private GatewayOnlineLogService service;

    @BeforeEach
    public void setUp() {
        logRepository = mock(GatewayOnlineLogRepository.class);
        gatewayRepository = mock(GatewayRepository.class);
        service = new GatewayOnlineLogService(logRepository, gatewayRepository);
    }

    private GatewayOnlineLog entry(String eventType) {
        GatewayOnlineLog entry = new GatewayOnlineLog();
        entry.setGatewayCode("GW0001");
        entry.setEventType(eventType);
        return entry;
    }

    @Test
    public void recordFillsMissingEventTimeAndSaves() {
        GatewayOnlineLog log = entry(GatewayOnlineLog.EVENT_ONLINE);
        log.setConnectType(GatewayOnlineLog.CONNECT_FIRST);

        GatewayOnlineLog saved = service.record(log);

        assertNotNull(saved.getEventTime(), "eventTime 缺失时由 service 层补当前时间");
        verify(logRepository).save(saved);
    }

    @Test
    public void offlineEventMarksGatewayStatusOffline() {
        Gateway gateway = new Gateway();
        gateway.setDeviceId("GW0001");
        gateway.setStatus("ONLINE");
        when(gatewayRepository.findByDeviceId("GW0001")).thenReturn(Optional.of(gateway));

        GatewayOnlineLog log = entry(GatewayOnlineLog.EVENT_OFFLINE);
        service.record(log);

        assertEquals("OFFLINE", gateway.getStatus());
        assertNotNull(gateway.getUpdatedAt());
        verify(gatewayRepository).save(gateway);
        verify(logRepository).save(any(GatewayOnlineLog.class));
    }

    @Test
    public void offlineEventWithoutGatewayRecordOnlyLogs() {
        when(gatewayRepository.findByDeviceId("GWX")).thenReturn(Optional.empty());

        GatewayOnlineLog log = entry(GatewayOnlineLog.EVENT_OFFLINE);
        log.setGatewayCode("GWX");
        service.record(log);

        verify(logRepository).save(log);
        verify(gatewayRepository, never()).save(any(Gateway.class));
    }

    @Test
    public void onlineEventDoesNotTouchGatewayStatus() {
        when(gatewayRepository.findByDeviceId("GW0001")).thenReturn(Optional.of(new Gateway()));

        service.record(entry(GatewayOnlineLog.EVENT_ONLINE));

        // ONLINE 状态刷新由 GatewayOnlineHandler 负责，此处不重复写
        verify(gatewayRepository, never()).save(any(Gateway.class));
    }
}
