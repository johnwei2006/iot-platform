package com.iot.thirdparty.convert;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.thirdparty.mapper.ThirdDeviceMappingMapper;
import com.iot.thirdparty.mapper.ThirdMetricMappingMapper;
import com.iot.thirdparty.model.ThirdDeviceMapping;
import com.iot.thirdparty.model.ThirdMetricMapping;
import com.iot.thirdparty.mq.ThirdUplinkMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 指标映射驱动的转换器（M2）：厂商字段名 → 平台传感器/通道/类型 + scale/offset。
 *
 * <p>输入为「厂商设备 + 字段名→原始值」，输出按采集节点合并的 READING 事件，
 * 交 third.uplink → platform_java 合成 0x18 入库。一台厂商设备对应一个采集节点，
 * 该节点 iot_sensor 由 DeviceProvisioner 按默认指标集自动创建，channel 与 metric_mapping 一一对应。</p>
 */
@Component
public class PayloadConverter {

    private static final Logger log = LoggerFactory.getLogger(PayloadConverter.class);
    private static final Set<String> NON_METRIC_FIELDS = Set.of(
            "ts", "timestamp", "externalDeviceId", "externalId", "deviceCode", "deviceNo",
            "iotId", "gatewayCode", "nodeCode");

    private final ObjectMapper jsonMapper = new ObjectMapper();
    private final ThirdDeviceMappingMapper deviceMappingMapper;
    private final ThirdMetricMappingMapper metricMappingMapper;

    public PayloadConverter(ThirdDeviceMappingMapper deviceMappingMapper,
                            ThirdMetricMappingMapper metricMappingMapper) {
        this.deviceMappingMapper = deviceMappingMapper;
        this.metricMappingMapper = metricMappingMapper;
    }

    /** 转换厂商指标值为 READING 事件；无映射/无有效读数返回空列表。 */
    public List<ThirdUplinkMessage> convert(String vendorCode, String externalDeviceId,
                                            long ts, Map<String, Object> metrics) {
        ThirdDeviceMapping device = findDevice(vendorCode, externalDeviceId);
        if (device == null) {
            log.warn("no device mapping: vendor={} externalId={}", vendorCode, externalDeviceId);
            return List.of();
        }
        if (metrics == null || metrics.isEmpty()) {
            return List.of();
        }
        List<ThirdMetricMapping> mappings = metricMappingMapper.selectList(
                Wrappers.<ThirdMetricMapping>lambdaQuery()
                        .eq(ThirdMetricMapping::getVendorCode, vendorCode)
                        .eq(ThirdMetricMapping::getExternalDeviceId, externalDeviceId)
                        .eq(ThirdMetricMapping::getDataKind, ThirdMetricMapping.KIND_SENSOR)
                        .eq(ThirdMetricMapping::getStatus, ThirdMetricMapping.STATUS_ENABLED)
                        .eq(ThirdMetricMapping::getIsDeleted, 0));
        List<ThirdUplinkMessage.Reading> readings = new ArrayList<>();
        for (ThirdMetricMapping mapping : mappings) {
            Double number = toNumber(metrics.get(mapping.getExternalMetric()));
            if (number == null || mapping.getSensorCode() == null || mapping.getSensorCode().isEmpty()) {
                continue;
            }
            readings.add(new ThirdUplinkMessage.Reading(
                    mapping.getChannel() == null ? 0 : mapping.getChannel(),
                    mapping.getSensorCode(), transform(mapping, number)));
        }
        if (readings.isEmpty()) {
            return List.of();
        }
        ThirdUplinkMessage message = new ThirdUplinkMessage();
        message.setGatewayCode(device.getGatewayCode());
        message.setVendorCode(vendorCode);
        message.setExternalDeviceId(externalDeviceId);
        message.setEventType(ThirdUplinkMessage.EVENT_READING);
        message.setTs(ts > 0 ? ts : System.currentTimeMillis());
        message.setNodeCode(device.getCollectNodeCode());
        message.setReadings(readings);
        return List.of(message);
    }

    /**
     * MQTT 旧报文兼容入口：解析 devices/values 或根级指标对象，再按新指标映射转换。
     * 厂商设备编码从报文的 externalDeviceId/externalId/deviceCode/deviceNo 获取，topic 仅用于订阅。
     */
    public List<ThirdUplinkMessage> convertMqttPayload(String vendorCode, byte[] body) {
        if (body == null || body.length == 0) {
            return List.of();
        }
        JsonNode root;
        try {
            root = jsonMapper.readTree(body);
        } catch (Exception e) {
            log.warn("invalid mqtt payload json: vendor={} reason={}", vendorCode, e.getMessage());
            return List.of();
        }
        if (root == null || root.isNull()) {
            return List.of();
        }
        long ts = longValue(root.get("ts"), System.currentTimeMillis());
        JsonNode devices = root.get("devices");
        if (devices != null && devices.isArray()) {
            List<ThirdUplinkMessage> messages = new ArrayList<>();
            for (JsonNode device : devices) {
                String externalId = firstText(device, "externalDeviceId", "externalId", "deviceCode", "deviceNo");
                if (externalId.isEmpty()) {
                    continue;
                }
                messages.addAll(convert(vendorCode, externalId, ts, mqttMetrics(device)));
            }
            return messages;
        }
        String externalId = firstText(root, "externalDeviceId", "externalId", "deviceCode", "deviceNo");
        if (externalId.isEmpty()) {
            return List.of();
        }
        return convert(vendorCode, externalId, ts, mqttMetrics(root));
    }

    /** 数值变换：内置值 = 原始值 × scale + offset_value；无映射时原值透传。 */
    public double transform(ThirdMetricMapping mapping, double rawValue) {
        if (mapping == null) {
            return rawValue;
        }
        BigDecimal scale = mapping.getScale() == null ? BigDecimal.ONE : mapping.getScale();
        BigDecimal offset = mapping.getOffsetValue() == null ? BigDecimal.ZERO : mapping.getOffsetValue();
        return BigDecimal.valueOf(rawValue).multiply(scale).add(offset).doubleValue();
    }

    /** 厂商字段可能是数字或字符串（如 "-0.05"），null/空串/非数字返回 null。 */
    public static Double toNumber(Object raw) {
        if (raw instanceof Number) {
            return ((Number) raw).doubleValue();
        }
        if (raw instanceof String) {
            String text = ((String) raw).trim();
            if (text.isEmpty()) {
                return null;
            }
            try {
                return Double.valueOf(text);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    private static Map<String, Object> mqttMetrics(JsonNode node) {
        Map<String, Object> metrics = new LinkedHashMap<>();
        collectValues(metrics, node.get("values"));
        putScalars(metrics, node.get("metrics"));
        putScalars(metrics, node.get("data"));
        if (metrics.isEmpty() && node.isObject()) {
            node.fields().forEachRemaining(entry -> {
                if (!NON_METRIC_FIELDS.contains(entry.getKey())) {
                    Object value = scalar(entry.getValue());
                    if (value != null) {
                        metrics.put(entry.getKey(), value);
                    }
                }
            });
        }
        return metrics;
    }

    private static void collectValues(Map<String, Object> metrics, JsonNode values) {
        if (values == null || !values.isArray()) {
            return;
        }
        for (JsonNode item : values) {
            if (!item.isObject()) {
                continue;
            }
            String metric = firstText(item, "externalMetric", "typeCode", "metric", "field", "name", "key");
            if (metric.isEmpty()) {
                continue;
            }
            Object value = scalar(item.has("value") ? item.get("value") : item.get("v"));
            if (value != null) {
                metrics.put(metric, value);
            }
        }
    }

    private static void putScalars(Map<String, Object> metrics, JsonNode node) {
        if (node == null || !node.isObject()) {
            return;
        }
        node.fields().forEachRemaining(entry -> {
            Object value = scalar(entry.getValue());
            if (value != null) {
                metrics.put(entry.getKey(), value);
            }
        });
    }

    private static Object scalar(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.numberValue();
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        return node.isTextual() ? node.asText() : null;
    }

    private static String firstText(JsonNode node, String... fields) {
        for (String field : fields) {
            JsonNode value = node.get(field);
            if (value != null && !value.isNull()) {
                String text = value.asText().trim();
                if (!text.isEmpty()) {
                    return text;
                }
            }
        }
        return "";
    }

    private static long longValue(JsonNode node, long fallback) {
        if (node == null || node.isNull()) {
            return fallback;
        }
        if (node.isNumber()) {
            return node.longValue();
        }
        try {
            return Long.parseLong(node.asText().trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private ThirdDeviceMapping findDevice(String vendorCode, String externalDeviceId) {
        return deviceMappingMapper.selectOne(Wrappers.<ThirdDeviceMapping>lambdaQuery()
                .eq(ThirdDeviceMapping::getVendorCode, vendorCode)
                .eq(ThirdDeviceMapping::getExternalDeviceId, externalDeviceId)
                .eq(ThirdDeviceMapping::getStatus, ThirdDeviceMapping.STATUS_ENABLED)
                .eq(ThirdDeviceMapping::getIsDeleted, 0)
                .last("LIMIT 1"));
    }
}
