package com.iot.platform.service.thirdparty;

import com.iot.platform.mapper.ThirdControlMappingMapper;
import com.iot.platform.mapper.ThirdDeviceMappingMapper;
import com.iot.platform.mapper.ThirdEndpointMapper;
import com.iot.platform.mapper.ThirdMetricMappingMapper;
import com.iot.platform.mapper.ThirdVendorMapper;
import com.iot.platform.model.ThirdControlMapping;
import com.iot.platform.model.ThirdDeviceMapping;
import com.iot.platform.model.ThirdEndpoint;
import com.iot.platform.model.ThirdMetricMapping;
import com.iot.platform.model.ThirdVendor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 第三方对接配置维护：校验、唯一性与逻辑删除单测。 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class ThirdPartyConfigServiceTest {

    @Mock
    private ThirdVendorMapper vendorMapper;
    @Mock
    private ThirdEndpointMapper endpointMapper;
    @Mock
    private ThirdDeviceMappingMapper deviceMappingMapper;
    @Mock
    private ThirdMetricMappingMapper metricMappingMapper;
    @Mock
    private ThirdControlMappingMapper controlMappingMapper;

    private ThirdPartyConfigService service() {
        return new ThirdPartyConfigService(vendorMapper, endpointMapper,
                deviceMappingMapper, metricMappingMapper, controlMappingMapper);
    }

    private ThirdVendor vendor(String code) {
        ThirdVendor v = new ThirdVendor();
        v.setVendorCode(code);
        return v;
    }

    private ThirdDeviceMapping deviceMapping() {
        ThirdDeviceMapping m = new ThirdDeviceMapping();
        m.setVendorCode("JSY");
        m.setGatewayCode("JSY001");
        m.setExternalDeviceId("F0001102");
        m.setDeviceCategory("VALVE");
        m.setCollectNodeCode("JSY001_C1");
        m.setControlNodeCode("JSY001_K1");
        return m;
    }

    @Test
    public void saveVendorGeneratesIdAndTimestamps() {
        when(vendorMapper.selectCount(any())).thenReturn(0L);
        ThirdVendor saved = service().saveVendor(vendor("JSY"));
        assertEquals("JSY", saved.getVendorCode());
        assertEquals(0, saved.getIsDeleted());
        assertNotNull(saved.getId());
        verify(vendorMapper).insert(saved);
    }

    @Test
    public void saveVendorRejectsDuplicateCode() {
        when(vendorMapper.selectCount(any())).thenReturn(1L);
        assertThrows(IllegalArgumentException.class, () -> service().saveVendor(vendor("JSY")));
        verify(vendorMapper, never()).insert(any(ThirdVendor.class));
    }

    @Test
    public void saveVendorRequiresVendorCode() {
        assertThrows(IllegalArgumentException.class, () -> service().saveVendor(new ThirdVendor()));
    }

    @Test
    public void deleteVendorMarksDeleted() {
        ThirdVendor existing = vendor("JSY");
        existing.setId("v1");
        existing.setIsDeleted(0);
        when(vendorMapper.selectById("v1")).thenReturn(existing);
        service().deleteVendor("v1");
        assertEquals(1, existing.getIsDeleted());
    }

    @Test
    public void saveEndpointRequiresVendorExistence() {
        ThirdEndpoint endpoint = new ThirdEndpoint();
        endpoint.setVendorCode("JSY");
        endpoint.setChannelType("REST");
        when(vendorMapper.selectOne(any())).thenReturn(null);
        assertThrows(IllegalArgumentException.class, () -> service().saveEndpoint(endpoint));
        verify(endpointMapper, never()).insert(any(ThirdEndpoint.class));
    }

    @Test
    public void saveEndpointRejectsUnknownChannelType() {
        ThirdEndpoint endpoint = new ThirdEndpoint();
        endpoint.setVendorCode("JSY");
        endpoint.setChannelType("HTTP");
        assertThrows(IllegalArgumentException.class, () -> service().saveEndpoint(endpoint));
    }

    @Test
    public void saveEndpointWithPasswordLoginSucceeds() {
        ThirdEndpoint endpoint = new ThirdEndpoint();
        endpoint.setVendorCode("JSY");
        endpoint.setChannelType("REST");
        endpoint.setAuthType("PASSWORD_LOGIN");
        endpoint.setLoginPath("/login");
        endpoint.setExtraParams("{\"landId\":186}");
        when(vendorMapper.selectOne(any())).thenReturn(vendor("JSY"));
        ThirdEndpoint saved = service().saveEndpoint(endpoint);
        assertNotNull(saved.getId());
        verify(endpointMapper).insert(endpoint);
    }

    @Test
    public void saveDeviceMappingRequiresBothNodes() {
        ThirdDeviceMapping mapping = deviceMapping();
        mapping.setControlNodeCode(null);
        assertThrows(IllegalArgumentException.class, () -> service().saveDeviceMapping(mapping));
    }

    @Test
    public void saveDeviceMappingChecksUniqueness() {
        ThirdDeviceMapping mapping = deviceMapping();
        when(vendorMapper.selectOne(any())).thenReturn(vendor("JSY"));
        when(deviceMappingMapper.selectCount(any())).thenReturn(1L);
        assertThrows(IllegalArgumentException.class, () -> service().saveDeviceMapping(mapping));
        verify(deviceMappingMapper, never()).insert(any(ThirdDeviceMapping.class));
    }

    @Test
    public void saveDeviceMappingInsertsWhenUnique() {
        ThirdDeviceMapping mapping = deviceMapping();
        when(vendorMapper.selectOne(any())).thenReturn(vendor("JSY"));
        when(deviceMappingMapper.selectCount(any())).thenReturn(0L);
        ThirdDeviceMapping saved = service().saveDeviceMapping(mapping);
        assertNotNull(saved.getId());
        assertEquals("JSY001_C1", saved.getCollectNodeCode());
        verify(deviceMappingMapper).insert(mapping);
    }

    @Test
    public void deleteDeviceMappingMarksDeleted() {
        ThirdDeviceMapping existing = deviceMapping();
        existing.setId("m1");
        existing.setIsDeleted(0);
        when(deviceMappingMapper.selectById("m1")).thenReturn(existing);
        ArgumentCaptor<ThirdDeviceMapping> captor = ArgumentCaptor.forClass(ThirdDeviceMapping.class);
        service().deleteDeviceMapping("m1");
        verify(deviceMappingMapper).updateById(captor.capture());
        assertEquals(1, captor.getValue().getIsDeleted());
    }

    @Test
    public void saveMetricMappingDefaultsScaleAndOffset() {
        ThirdMetricMapping mapping = new ThirdMetricMapping();
        mapping.setVendorCode("JSY");
        mapping.setExternalDeviceId("F0001102");
        mapping.setExternalMetric("press1");
        mapping.setSensorCode("s_JSY_F0001102_press1");
        mapping.setChannel(1);
        when(vendorMapper.selectOne(any())).thenReturn(vendor("JSY"));
        when(metricMappingMapper.selectCount(any())).thenReturn(0L);
        ThirdMetricMapping saved = service().saveMetricMapping(mapping);
        assertEquals(BigDecimal.ONE, saved.getScale());
        assertEquals(BigDecimal.ZERO, saved.getOffsetValue());
        assertEquals("SENSOR", saved.getDataKind());
        verify(metricMappingMapper).insert(mapping);
    }

    @Test
    public void saveMetricMappingRejectsDuplicate() {
        ThirdMetricMapping mapping = new ThirdMetricMapping();
        mapping.setVendorCode("JSY");
        mapping.setExternalDeviceId("F0001102");
        mapping.setExternalMetric("press1");
        when(vendorMapper.selectOne(any())).thenReturn(vendor("JSY"));
        when(metricMappingMapper.selectCount(any())).thenReturn(1L);
        assertThrows(IllegalArgumentException.class, () -> service().saveMetricMapping(mapping));
    }

    @Test
    public void saveControlMappingDefaultsSyncMode() {
        ThirdControlMapping mapping = new ThirdControlMapping();
        mapping.setVendorCode("JSY");
        mapping.setDeviceCategory("VALVE");
        mapping.setAction("ON");
        mapping.setHttpPath("/valveControl");
        mapping.setBodyTemplate("{\"deviceCode\":\"{externalId}\"}");
        when(vendorMapper.selectOne(any())).thenReturn(vendor("JSY"));
        when(controlMappingMapper.selectCount(any())).thenReturn(0L);
        ThirdControlMapping saved = service().saveControlMapping(mapping);
        assertEquals("SYNC_RESULT", saved.getFeedbackMode());
        verify(controlMappingMapper).insert(mapping);
    }

    @Test
    public void saveControlMappingRejectsInvalidFeedbackMode() {
        ThirdControlMapping mapping = new ThirdControlMapping();
        mapping.setVendorCode("JSY");
        mapping.setDeviceCategory("VALVE");
        mapping.setAction("ON");
        mapping.setHttpPath("/valveControl");
        mapping.setFeedbackMode("UNKNOWN");
        assertThrows(IllegalArgumentException.class, () -> service().saveControlMapping(mapping));
    }
}
