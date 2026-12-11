package com.iot.platform.service.gateway;

import com.iot.platform.model.Gateway;
import com.iot.platform.model.GatewayBindLog;
import com.iot.platform.repository.gateway.GatewayBindLogRepository;
import com.iot.platform.repository.gateway.GatewayRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 网关绑定服务单测：条件更新语义、事件落库、参数校验。 */
public class GatewayBindServiceTest {

    private GatewayRepository gatewayRepository;
    private GatewayBindLogRepository bindLogRepository;
    private GatewayBindService service;

    @BeforeEach
    public void setUp() {
        gatewayRepository = mock(GatewayRepository.class);
        bindLogRepository = mock(GatewayBindLogRepository.class);
        service = new GatewayBindService(gatewayRepository, new GatewayBindLogService(bindLogRepository));
    }

    private Gateway gateway() {
        Gateway gateway = new Gateway();
        gateway.setId("gw-id-1");
        gateway.setDeviceId("GW0001");
        return gateway;
    }

    @Test
    public void bindUpdatesOrgAndRecordsLogForUserOperator() {
        when(gatewayRepository.findByDeviceId("GW0001")).thenReturn(Optional.of(gateway()));
        when(gatewayRepository.bindOrg(eq("GW0001"), eq("000001"), eq("user-1"))).thenReturn(1);

        Gateway result = service.bind("GW0001", "000001", GatewayBindLog.OPERATOR_USER, "user-1");

        assertEquals("gw-id-1", result.getId());
        verify(gatewayRepository).bindOrg("GW0001", "000001", "user-1");
        verify(bindLogRepository).save(any(GatewayBindLog.class));
    }

    @Test
    public void bindWithWechatOperatorLeavesOwnerUnchanged() {
        when(gatewayRepository.findByDeviceId("GW0001")).thenReturn(Optional.of(gateway()));
        when(gatewayRepository.bindOrg(eq("GW0001"), eq("000001"), isNull())).thenReturn(1);

        service.bind("GW0001", "000001", GatewayBindLog.OPERATOR_WECHAT, "openid-abc");

        verify(gatewayRepository).bindOrg("GW0001", "000001", null);
        verify(bindLogRepository).save(any(GatewayBindLog.class));
    }

    @Test
    public void alreadyBoundThrowsIllegalStateAndSkipsLog() {
        when(gatewayRepository.findByDeviceId("GW0001")).thenReturn(Optional.of(gateway()));
        when(gatewayRepository.bindOrg(anyString(), anyString(), any())).thenReturn(0);

        assertThrows(IllegalStateException.class,
                () -> service.bind("GW0001", "000001", GatewayBindLog.OPERATOR_USER, "user-1"));
        verify(bindLogRepository, never()).save(any(GatewayBindLog.class));
    }

    @Test
    public void unknownGatewayThrowsIllegalArgument() {
        when(gatewayRepository.findByDeviceId("GW0001")).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class,
                () -> service.bind("GW0001", "000001", GatewayBindLog.OPERATOR_USER, "user-1"));
        verify(gatewayRepository, never()).bindOrg(anyString(), anyString(), any());
    }

    @Test
    public void blankGatewayCodeOrOrgCodeRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> service.bind(" ", "000001", GatewayBindLog.OPERATOR_USER, "user-1"));
        assertThrows(IllegalArgumentException.class,
                () -> service.bind("GW0001", "", GatewayBindLog.OPERATOR_USER, "user-1"));
        verify(gatewayRepository, never()).bindOrg(anyString(), anyString(), any());
    }
}
