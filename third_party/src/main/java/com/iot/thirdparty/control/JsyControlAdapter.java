package com.iot.thirdparty.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.thirdparty.model.ThirdControlMapping;
import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.mq.ThirdDownlinkMessage;
import com.iot.thirdparty.rest.JsyPullAdapter;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/** 及时雨控制兜底：未配置 control_mapping 时生成默认 http_path/模板，反馈默认轮询状态。 */
@Component
public class JsyControlAdapter implements ControlAdapter {

    private static final String DEFAULT_TEMPLATE =
            "{\"companyId\":\"{param:companyId}\",\"landId\":\"{param:landId}\"," +
                    "\"userId\":\"{param:userId}\",\"deviceCode\":\"{externalId}\"," +
                    "\"channel\":{channel},\"action\":\"{action}\",\"value\":{value}}";

    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    public String vendorCode() {
        return "JSY";
    }

    @Override
    public ThirdControlMapping syntheticMapping(ThirdEndpoint endpoint, ThirdDownlinkMessage message) {
        Map<String, Object> extra = JsyPullAdapter.parseExtra(endpoint == null ? null : endpoint.getExtraParams());
        String path = firstText(extra, "controlPath", "controlPaths." + lower(message.getAction()),
                "controlPaths.control", "paths.control");
        if (path.isEmpty()) {
            throw new IllegalArgumentException("JSY control path is not configured: " + message.getAction());
        }
        ThirdControlMapping mapping = new ThirdControlMapping();
        mapping.setVendorCode("JSY");
        mapping.setDeviceCategory("GENERIC");
        mapping.setAction(message.getAction());
        mapping.setHttpPath(path);
        mapping.setBodyTemplate(text(extra.get("controlBodyTemplate"), DEFAULT_TEMPLATE));
        mapping.setSuccessCondition(text(extra.get("controlSuccessCondition"), "code=200"));
        mapping.setFeedbackMode(text(extra.get("controlFeedbackMode"), ThirdControlMapping.MODE_POLL));
        Map<String, Object> controlExtra = new LinkedHashMap<>();
        controlExtra.put("statusMetric", text(extra.get("statusMetric"), "valveSwitchState"));
        mapping.setExtraParams(json(controlExtra));
        mapping.setStatus(ThirdControlMapping.STATUS_ENABLED);
        mapping.setIsDeleted(0);
        return mapping;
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
