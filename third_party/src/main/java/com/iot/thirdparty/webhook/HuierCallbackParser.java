package com.iot.thirdparty.webhook;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.thirdparty.spi.DeviceSnapshot;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/** 慧尔回调报文解析：deviceType 01 电动阀 / 02 施肥机，messageType control/process。 */
public class HuierCallbackParser {

    private final ObjectMapper mapper = new ObjectMapper();

    /** 解析回调 JSON；deviceNo/data 缺失或非法时抛 IllegalArgumentException。 */
    public DeviceSnapshot parse(byte[] body) {
        JsonNode root;
        try {
            root = mapper.readTree(body);
        } catch (Exception e) {
            throw new IllegalArgumentException("invalid webhook JSON", e);
        }
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("webhook body must be a JSON object");
        }
        String deviceNo = root.path("deviceNo").asText("").trim();
        if (deviceNo.isEmpty()) {
            throw new IllegalArgumentException("deviceNo is required");
        }
        String deviceType = root.path("deviceType").asText("").trim();
        String category;
        if ("01".equals(deviceType)) {
            category = "HUIER_VALVE";
        } else if ("02".equals(deviceType)) {
            category = "HUIER_FERT";
        } else {
            throw new IllegalArgumentException("deviceType must be 01 or 02: " + deviceType);
        }
        String messageType = root.path("messageType").asText("").trim();
        JsonNode data = root.get("data");
        if (data == null || data.isNull()) {
            throw new IllegalArgumentException("data is required");
        }
        if (data.isTextual()) {
            try {
                data = mapper.readTree(data.asText());
            } catch (Exception e) {
                throw new IllegalArgumentException("data must be a JSON object", e);
            }
        }
        if (!data.isObject()) {
            throw new IllegalArgumentException("data must be a JSON object");
        }
        Map<String, Object> metrics = new LinkedHashMap<>();
        Iterator<String> fields = data.fieldNames();
        while (fields.hasNext()) {
            String field = fields.next();
            JsonNode value = data.get(field);
            if (value == null || value.isNull() || value.isObject() || value.isArray()) {
                continue;
            }
            metrics.put(field, value.isNumber() ? value.numberValue()
                    : value.isBoolean() ? value.booleanValue() : value.asText());
        }
        Boolean online = onlineOf(category, data);
        return new DeviceSnapshot(deviceNo, category, online, metrics, Map.of("messageType", messageType));
    }

    static Boolean onlineOf(String category, JsonNode data) {
        if ("HUIER_VALVE".equals(category)) {
            String runStatus = data.path("runStatus").asText("");
            if (!runStatus.isEmpty()) {
                return "1".equals(runStatus);
            }
        } else {
            String tankStatus = data.path("tankStatus").asText("");
            if (!tankStatus.isEmpty()) {
                return true; // 收到施肥机状态即视为设备可达
            }
        }
        return null;
    }
}
