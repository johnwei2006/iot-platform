package com.iot.thirdparty.provision;

import com.iot.thirdparty.mapper.ThirdDeviceMappingMapper;
import com.iot.thirdparty.mapper.ThirdMetricMappingMapper;
import com.iot.thirdparty.mapper.VirtualDeviceCtrlMapper;
import com.iot.thirdparty.mapper.VirtualGatewayMapper;
import com.iot.thirdparty.mapper.VirtualNodeMapper;
import com.iot.thirdparty.mapper.VirtualSensorMapper;
import com.iot.thirdparty.model.ThirdDeviceMapping;
import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.model.VirtualDeviceCtrl;
import com.iot.thirdparty.model.VirtualGateway;
import com.iot.thirdparty.model.VirtualNode;
import com.iot.thirdparty.model.VirtualSensor;
import com.iot.thirdparty.spi.DeviceSnapshot;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class DeviceProvisionerTest {

    @Mock
    private ThirdDeviceMappingMapper deviceMappingMapper;
    @Mock
    private ThirdMetricMappingMapper metricMappingMapper;
    @Mock
    private VirtualGatewayMapper gatewayMapper;
    @Mock
    private VirtualNodeMapper nodeMapper;
    @Mock
    private VirtualSensorMapper sensorMapper;
    @Mock
    private VirtualDeviceCtrlMapper deviceCtrlMapper;

    private ThirdEndpoint endpoint() {
        ThirdEndpoint endpoint = new ThirdEndpoint();
        endpoint.setId("e1");
        endpoint.setVendorCode("JSY");
        endpoint.setGatewayCode("JSY_GW");
        return endpoint;
    }

    private DeviceProvisioner provisioner() {
        return new DeviceProvisioner(deviceMappingMapper, metricMappingMapper, gatewayMapper,
                nodeMapper, sensorMapper, deviceCtrlMapper);
    }

    @Test
    public void provisionsGatewayNodesSensorsAndMappings() {
        when(deviceMappingMapper.selectOne(any())).thenReturn(null);
        when(deviceMappingMapper.selectCount(any())).thenReturn(0L);
        when(gatewayMapper.selectOne(any())).thenReturn(null);
        when(nodeMapper.selectOne(any())).thenReturn(null);
        when(sensorMapper.selectOne(any())).thenReturn(null);
        when(deviceCtrlMapper.selectOne(any())).thenReturn(null);
        when(metricMappingMapper.selectOne(any())).thenReturn(null);
        DeviceSnapshot snapshot = new DeviceSnapshot("ext-01", "VALVE", true,
                Map.of("press1", 0.5), Map.of("landId", "L1"));

        ThirdDeviceMapping mapping = provisioner().ensure(endpoint(), snapshot);

        assertNotNull(mapping.getId());
        assertEquals("JSY", mapping.getVendorCode());
        assertEquals("JSY_GW", mapping.getGatewayCode());
        assertEquals("ext-01", mapping.getExternalDeviceId());
        assertEquals("JSY_GW_C1", mapping.getCollectNodeCode());
        assertEquals("JSY_GW_K1", mapping.getControlNodeCode());
        assertEquals(0, mapping.getStatus().intValue());

        ArgumentCaptor<ThirdDeviceMapping> mappingCaptor = ArgumentCaptor.forClass(ThirdDeviceMapping.class);
        verify(deviceMappingMapper, times(1)).insert(mappingCaptor.capture());
        assertNotNull(mappingCaptor.getValue().getCreateTime());
        assertNotNull(mappingCaptor.getValue().getUpdateTime());

        verify(gatewayMapper, times(1)).insert(any(VirtualGateway.class));
        verify(nodeMapper, times(2)).insert(any(VirtualNode.class));
        verify(deviceCtrlMapper, times(1)).insert(any(VirtualDeviceCtrl.class));
        verify(sensorMapper, times(6)).insert(any(VirtualSensor.class));
        verify(metricMappingMapper, times(6)).insert(any(com.iot.thirdparty.model.ThirdMetricMapping.class));

        ArgumentCaptor<VirtualSensor> sensorCaptor = ArgumentCaptor.forClass(VirtualSensor.class);
        verify(sensorMapper, times(6)).insert(sensorCaptor.capture());
        assertTrue(sensorCaptor.getAllValues().stream().anyMatch(s ->
                s.getSensorCode().contains("press1") && "1".equals(s.getChannel())));
    }

    @Test
    public void existingDeviceReturnsWithoutWrites() {
        ThirdDeviceMapping existing = new ThirdDeviceMapping();
        existing.setId("dm-existing");
        existing.setVendorCode("JSY");
        existing.setExternalDeviceId("ext-01");
        when(deviceMappingMapper.selectOne(any())).thenReturn(existing);

        ThirdDeviceMapping result = provisioner().ensure(endpoint(),
                new DeviceSnapshot("ext-01", "VALVE", true, Map.of(), Map.of()));

        assertSame(existing, result);
        verify(deviceMappingMapper, never()).insert(any(ThirdDeviceMapping.class));
        verifyNoInteractions(gatewayMapper, nodeMapper, sensorMapper, deviceCtrlMapper);
    }
}
