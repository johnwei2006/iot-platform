package com.iot.thirdparty.convert;

import com.iot.thirdparty.mapper.ThirdDeviceMappingMapper;
import com.iot.thirdparty.mapper.ThirdMetricMappingMapper;
import com.iot.thirdparty.model.ThirdDeviceMapping;
import com.iot.thirdparty.model.ThirdMetricMapping;
import com.iot.thirdparty.mq.ThirdUplinkMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** M2 指标映射转换器：数值变换、同节点合并、未知设备过滤与 MQTT 旧报文兼容。 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class PayloadConverterTest {

    @Mock
    private ThirdDeviceMappingMapper deviceMappingMapper;
    @Mock
    private ThirdMetricMappingMapper metricMappingMapper;

    private PayloadConverter converter;

    @BeforeEach
    public void setUp() {
        converter = new PayloadConverter(deviceMappingMapper, metricMappingMapper);
    }

    private ThirdDeviceMapping device() {
        ThirdDeviceMapping m = new ThirdDeviceMapping();
        m.setId("dm-1");
        m.setVendorCode("JSY");
        m.setGatewayCode("JSY_GW");
        m.setExternalDeviceId("ext-01");
        m.setDeviceCategory("VALVE");
        m.setCollectNodeCode("JSY_GW_C1");
        m.setControlNodeCode("JSY_GW_K1");
        m.setStatus(ThirdDeviceMapping.STATUS_ENABLED);
        m.setIsDeleted(0);
        return m;
    }

    private ThirdMetricMapping metric(String externalMetric, String sensorCode, int channel,
                                      String scale, String offset) {
        ThirdMetricMapping m = new ThirdMetricMapping();
        m.setId("mm-" + externalMetric);
        m.setVendorCode("JSY");
        m.setExternalDeviceId("ext-01");
        m.setExternalMetric(externalMetric);
        m.setDataKind(ThirdMetricMapping.KIND_SENSOR);
        m.setSensorCode(sensorCode);
        m.setChannel(channel);
        m.setSensorClassType("3");
        m.setUnit("MPa");
        m.setScale(new BigDecimal(scale));
        m.setOffsetValue(new BigDecimal(offset));
        m.setStatus(ThirdMetricMapping.STATUS_ENABLED);
        m.setIsDeleted(0);
        return m;
    }

    @Test
    public void convertsMetricsToReadingGroupedByCollectNode() {
        when(deviceMappingMapper.selectOne(any())).thenReturn(device());
        when(metricMappingMapper.selectList(any())).thenReturn(List.of(
                metric("press1", "s_press1", 1, "1", "0"),
                metric("ph", "s_ph", 2, "1", "0")));

        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("press1", 25.6);
        metrics.put("ph", "6.8");
        List<ThirdUplinkMessage> messages = converter.convert("JSY", "ext-01", 1797577000000L, metrics);

        assertEquals(1, messages.size());
        ThirdUplinkMessage first = messages.get(0);
        assertEquals(ThirdUplinkMessage.EVENT_READING, first.getEventType());
        assertEquals("JSY_GW", first.getGatewayCode());
        assertEquals("JSY", first.getVendorCode());
        assertEquals("ext-01", first.getExternalDeviceId());
        assertEquals("JSY_GW_C1", first.getNodeCode());
        assertEquals(1797577000000L, first.getTs());
        assertEquals(2, first.getReadings().size());
        assertEquals(1, first.getReadings().get(0).getChannel());
        assertEquals("s_press1", first.getReadings().get(0).getSensorCode());
        assertEquals(25.6, first.getReadings().get(0).getValue(), 1e-9);
        assertEquals(2, first.getReadings().get(1).getChannel());
        assertEquals(6.8, first.getReadings().get(1).getValue(), 1e-9);
    }

    @Test
    public void appliesScaleOffsetAndSkipsInvalidValues() {
        when(deviceMappingMapper.selectOne(any())).thenReturn(device());
        when(metricMappingMapper.selectList(any())).thenReturn(List.of(
                metric("scaled", "s_scaled", 1, "0.1", "-5")));
        Map<String, Object> metrics = new LinkedHashMap<>();
        metrics.put("scaled", "306");
        metrics.put("bad", "N/A");

        List<ThirdUplinkMessage> messages = converter.convert("JSY", "ext-01", 0L, metrics);

        assertEquals(1, messages.size());
        assertEquals(1, messages.get(0).getReadings().size());
        assertEquals(306 * 0.1 - 5, messages.get(0).getReadings().get(0).getValue(), 1e-9);
        assertTrue(messages.get(0).getTs() > 0);
    }

    @Test
    public void transformWithoutMappingPassesThrough() {
        assertEquals(25.6, converter.transform(null, 25.6), 1e-9);
    }

    @Test
    public void unknownDeviceOrEmptyMetricsReturnsEmpty() {
        when(deviceMappingMapper.selectOne(any())).thenReturn(null);
        assertTrue(converter.convert("JSY", "ghost", 1L, Map.of("press1", 1)).isEmpty());

        when(deviceMappingMapper.selectOne(any())).thenReturn(device());
        assertTrue(converter.convert("JSY", "ext-01", 1L, Map.of()).isEmpty());
    }

    @Test
    public void mqttDevicesPayloadUsesMqttValues() {
        when(deviceMappingMapper.selectOne(any())).thenReturn(device());
        when(metricMappingMapper.selectList(any())).thenReturn(List.of(
                metric("1", "s_press1", 1, "1", "0")));
        String payload = "{\"ts\":1797577000000,\"devices\":[{\"externalId\":\"ext-01\"," +
                "\"channel\":1,\"values\":[{\"typeCode\":\"1\",\"value\":25.6}]}]}";

        List<ThirdUplinkMessage> messages = converter.convertMqttPayload("JSY",
                payload.getBytes(StandardCharsets.UTF_8));

        assertEquals(1, messages.size());
        assertEquals(1797577000000L, messages.get(0).getTs());
        assertEquals(25.6, messages.get(0).getReadings().get(0).getValue(), 1e-9);
    }

    @Test
    public void mqttInvalidJsonOrMissingDeviceIdReturnsEmpty() {
        assertTrue(converter.convertMqttPayload("JSY",
                "not-json".getBytes(StandardCharsets.UTF_8)).isEmpty());
        assertTrue(converter.convertMqttPayload("JSY",
                "{\"ts\":1}".getBytes(StandardCharsets.UTF_8)).isEmpty());
    }

    @Test
    public void toNumberHandlesNumbersStringsAndInvalidValues() {
        assertEquals(12.5, PayloadConverter.toNumber(12.5), 1e-9);
        assertEquals(-0.05, PayloadConverter.toNumber("-0.05"), 1e-9);
        assertNull(PayloadConverter.toNumber(""));
        assertNull(PayloadConverter.toNumber("N/A"));
        assertNull(PayloadConverter.toNumber(null));
        assertNull(PayloadConverter.toNumber(new Object()));
    }
}
