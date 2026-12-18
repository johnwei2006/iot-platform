package com.iot.platform.service.device;

import com.iot.platform.model.Gateway;
import com.iot.platform.repository.device.DeviceCtrlRepository;
import com.iot.platform.repository.gateway.GatewayRepository;
import com.iot.platform.repository.node.NodeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Date;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class DeviceOfflineScanServiceTest {

    private GatewayRepository gatewayRepository;
    private NodeRepository nodeRepository;
    private DeviceCtrlRepository deviceCtrlRepository;
    private DeviceOfflineScanService service;

    @BeforeEach
    public void setUp() {
        gatewayRepository = mock(GatewayRepository.class);
        nodeRepository = mock(NodeRepository.class);
        deviceCtrlRepository = mock(DeviceCtrlRepository.class);
        service = new DeviceOfflineScanService(gatewayRepository, nodeRepository, deviceCtrlRepository);
        ReflectionTestUtils.setField(service, "enabled", true);
        ReflectionTestUtils.setField(service, "gatewayOfflineSeconds", 180L);
        ReflectionTestUtils.setField(service, "nodeOfflineSeconds", 300L);
    }

    @Test
    public void cascadeOfflineGatewayToNodesAndDevices() {
        Gateway offline = new Gateway();
        offline.setDeviceId("GW1");
        when(gatewayRepository.findByStatus("OFFLINE")).thenReturn(List.of(offline));
        when(nodeRepository.findOfflineNodeCodes()).thenReturn(List.of("NODE1", "NODE2"));

        service.doScan();

        verify(gatewayRepository).markOfflineStale(any(Date.class));
        verify(nodeRepository).markOfflineByGatewayCodes(eq(java.util.Set.of("GW1")));
        verify(nodeRepository).markOfflineStale(any(Date.class));
        verify(deviceCtrlRepository).markOfflineByNodeCodes(eq(List.of("NODE1", "NODE2")));
    }

    @Test
    public void noOfflineGatewaySkipsCascadeButStillScansStale() {
        when(gatewayRepository.findByStatus("OFFLINE")).thenReturn(List.of());
        when(nodeRepository.findOfflineNodeCodes()).thenReturn(List.of());

        service.doScan();

        verify(gatewayRepository).markOfflineStale(any(Date.class));
        verify(nodeRepository).markOfflineByGatewayCodes(eq(java.util.Set.of()));
        verify(nodeRepository).markOfflineStale(any(Date.class));
        verify(deviceCtrlRepository).markOfflineByNodeCodes(eq(List.of()));
    }

    @Test
    public void disabledScanDoesNothing() {
        ReflectionTestUtils.setField(service, "enabled", false);

        service.scan();

        verify(gatewayRepository, never()).markOfflineStale(any(Date.class));
        verify(nodeRepository, never()).markOfflineByGatewayCodes(anyCollection());
        verify(deviceCtrlRepository, never()).markOfflineByNodeCodes(anyCollection());
    }

    @Test
    public void repositoryFailureDoesNotPropagate() {
        when(gatewayRepository.markOfflineStale(any(Date.class)))
                .thenThrow(new RuntimeException("db down"));

        service.scan();

        verify(nodeRepository, never()).markOfflineByGatewayCodes(anyCollection());
    }
}
