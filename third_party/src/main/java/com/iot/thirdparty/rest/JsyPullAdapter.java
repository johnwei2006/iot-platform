package com.iot.thirdparty.rest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.spi.DeviceSnapshot;
import com.iot.thirdparty.spi.VendorPullAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 及时雨滴灌 OpenAPI 拉取适配器（6 类设备）。
 *
 * <p>及时雨文档的 URL 在 doc 表格中未以可提取文本给出，因此接口路径由 endpoint.extra_params
 * 的 paths 配置下发（联调时按厂商实际 URL 填写），账号级参数（companyId/landId/userId）同样来自 extra_params。
 * paths 键：valve/fertilizer/head/weather/insect/spore（各对应运行状态接口）；可选 *List 键做设备发现。</p>
 */
@Component
public class JsyPullAdapter implements VendorPullAdapter {

    private static final Logger log = LoggerFactory.getLogger(JsyPullAdapter.class);
    private static final String[] CATEGORIES = {
            "VALVE", "FERTIGATOR", "HEAD", "WEATHER", "INSECT", "SPOR"
    };

    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public String vendorCode() {
        return "JSY";
    }

    @Override
    public List<DeviceSnapshot> pull(ThirdEndpoint endpoint, VendorRestClient client) {
        Map<String, Object> extra = parseExtra(endpoint.getExtraParams());
        @SuppressWarnings("unchecked")
        Map<String, Object> paths = extra.get("paths") instanceof Map
                ? (Map<String, Object>) extra.get("paths") : Map.of();
        List<DeviceSnapshot> snapshots = new ArrayList<>();
        for (String category : CATEGORIES) {
            String key = category.toLowerCase();
            Object path = paths.get(key);
            if (path == null || String.valueOf(path).isEmpty()) {
                log.debug("jsy category not configured: {}", category);
                continue;
            }
            Map<String, Object> body = new LinkedHashMap<>(extra);
            body.remove("paths");
            try {
                JsonNode response = client.post(endpoint, String.valueOf(path), body);
                JsonNode data = response.path("data");
                if (!data.isArray()) {
                    log.warn("jsy status response has no data array: category={} code={}",
                            category, response.path("code").asText());
                    continue;
                }
                for (JsonNode item : data) {
                    DeviceSnapshot snapshot = toSnapshot(category, item);
                    if (snapshot != null) {
                        snapshots.add(snapshot);
                    }
                }
            } catch (Exception e) {
                log.error("jsy pull failed: category={} reason={}", category, e.getMessage());
            }
        }
        return snapshots;
    }

    /** Vendor 响应字段 → 指标 map（deviceCode/deviceId/iotId 等标识字段不进指标）。 */
    DeviceSnapshot toSnapshot(String category, JsonNode item) {
        String deviceCode = text(item, "deviceCode");
        if (deviceCode.isEmpty()) {
            deviceCode = text(item, "deviceId");
        }
        if (deviceCode.isEmpty()) {
            return null;
        }
        Map<String, Object> metrics = new LinkedHashMap<>();
        Iterator<String> fields = item.fieldNames();
        while (fields.hasNext()) {
            String field = fields.next();
            if (field.equals("deviceCode") || field.equals("deviceId") || field.equals("iotId")
                    || field.equals("waterOutletName") || field.equals("landId")) {
                continue;
            }
            JsonNode value = item.get(field);
            if (value == null || value.isNull() || value.isObject() || value.isArray()) {
                continue;
            }
            metrics.put(field, value.isNumber() ? value.numberValue()
                    : value.isBoolean() ? value.booleanValue() : value.asText());
        }
        Boolean online = onlineOf(item);
        Map<String, Object> extra = new LinkedHashMap<>();
        if (!text(item, "waterOutletName").isEmpty()) {
            extra.put("waterOutletName", text(item, "waterOutletName"));
        }
        return new DeviceSnapshot(deviceCode, category, online, metrics, extra);
    }

    static Boolean onlineOf(JsonNode item) {
        JsonNode online = item.get("online");
        if (online != null && online.isBoolean()) {
            return online.booleanValue();
        }
        JsonNode status = item.get("onlineStatus");
        if (status != null && !status.isNull()) {
            String text = status.asText().trim().toLowerCase();
            if (text.equals("online") || text.equals("1") || text.equals("true")) {
                return true;
            }
            if (text.equals("offline") || text.equals("0") || text.equals("false")) {
                return false;
            }
        }
        JsonNode numeric = item.get("status");
        if (numeric != null) {
            if (numeric.isNumber()) {
                return numeric.asInt() == 1;
            }
            if (numeric.isTextual()) {
                String text = numeric.asText().trim();
                if (text.equals("1")) {
                    return true;
                }
                if (text.equals("0")) {
                    return false;
                }
            }
        }
        return null;
    }

    static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? "" : value.asText().trim();
    }

    public static Map<String, Object> parseExtra(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return new LinkedHashMap<>();
        }
        try {
            JsonNode node = new ObjectMapper().readTree(raw);
            Object value = toJavaValue(node);
            return value instanceof Map ? castMap(value) : new LinkedHashMap<>();
        } catch (Exception e) {
            log.warn("invalid endpoint extra_params: {}", e.getMessage());
            return new LinkedHashMap<>();
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Object value) {
        return (Map<String, Object>) value;
    }

    private static Object toJavaValue(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.numberValue();
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        if (node.isTextual()) {
            return node.asText();
        }
        if (node.isObject()) {
            Map<String, Object> map = new LinkedHashMap<>();
            node.fields().forEachRemaining(e -> map.put(e.getKey(), toJavaValue(e.getValue())));
            return map;
        }
        if (node.isArray()) {
            List<Object> list = new ArrayList<>();
            node.forEach(item -> list.add(toJavaValue(item)));
            return list;
        }
        return null;
    }
}
