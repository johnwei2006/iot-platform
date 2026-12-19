package com.iot.thirdparty.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.thirdparty.model.ThirdControlMapping;
import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.mq.ThirdDownlinkMessage;
import com.iot.thirdparty.rest.JsyPullAdapter;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/** 慧尔控制兜底：未配置 control_mapping 时生成默认 http_path/模板，反馈默认走回调。 */
@Component
public class HuierControlAdapter implements ControlAdapter {

    private static final String DEFAULT_TEMPLATE =
            "{\"deviceNo\":\"{externalId}\",\"action\":\"{action}\",\"value\":{value}}";

    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public String vendorCode() {
        return "HUIER";
    }

    @Override
    public ThirdControlMapping syntheticMapping(ThirdEndpoint endpoint, ThirdDownlinkMessage message) {
        Map<String, Object> extra = JsyPullAdapter.parseExtra(endpoint == null ? null : endpoint.getExtraParams());
        String path = firstText(extra, "controlPath", "paths.control", "paths." + lower(message.getAction()));
        if (path.isEmpty()) {
            throw new IllegalArgumentException("HUIER control path is not configured: " + message.getAction());
        }
        ThirdControlMapping mapping = new ThirdControlMapping();
        mapping.setVendorCode("HUIER");
        mapping.setDeviceCategory(deviceCategory(message));
        mapping.setAction(message.getAction());
        mapping.setHttpPath(path);
        mapping.setBodyTemplate(text(extra.get("controlBodyTemplate"), DEFAULT_TEMPLATE));
        mapping.setSuccessCondition(text(extra.get("controlSuccessCondition"), "code=200"));
        mapping.setFeedbackMode(text(extra.get("controlFeedbackMode"), ThirdControlMapping.MODE_CALLBACK));
        mapping.setExtraParams(json(Map.of("statusMetric", text(extra.get("statusMetric"), "runStatus"))));
        mapping.setStatus(ThirdControlMapping.STATUS_ENABLED);
        mapping.setIsDeleted(0);
        return mapping;
    }

    private static String deviceCategory(ThirdDownlinkMessage message) {
        return message.getAction() == null ? "HUIER_VALVE" : "HUIER_VALVE";
    }

    private static String lower(String value) {
        return value == null ? "" : value.toLowerCase();
    }

    private static String firstText(Map<String, Object> extra, String... keys) {
        for (String key : keys) {
            Object value = extra.get(key);
            if (value != null && !String.valueOf(value).isEmpty()) {
                return String.valueOf(value);
            }
        }
        return "";
    }

    private static String text(Object value, String fallback) {
        return value == null || String.valueOf(value).isEmpty() ? fallback : String.valueOf(value);
    }

    private String json(Map<String, Object> value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception e) {
            return new LinkedHashMap<>(value).toString();
        }
    }
}
