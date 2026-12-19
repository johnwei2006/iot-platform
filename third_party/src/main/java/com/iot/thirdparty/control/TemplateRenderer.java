package com.iot.thirdparty.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.thirdparty.model.ThirdControlMapping;
import com.iot.thirdparty.model.ThirdDeviceMapping;
import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.mq.ThirdDownlinkMessage;
import com.iot.thirdparty.rest.JsyPullAdapter;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 控制请求体模板渲染：{externalId} {channel} {value} {value:默认值} {param:xxx}。
 * 字符串按 JSON 转义，数字/布尔原样输出，缺失值输出 null。
 */
@Component
public class TemplateRenderer {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}]+)}");

    private final ObjectMapper mapper = new ObjectMapper();

    public String render(String template, Map<String, Object> context) {
        if (template == null || template.isBlank()) {
            return "{}";
        }
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuffer result = new StringBuffer();
        while (matcher.find()) {
            matcher.appendReplacement(result, Matcher.quoteReplacement(resolve(matcher.group(1).trim(), context)));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    /** 合并 endpoint/device/control_mapping 三级 extra_params，并放入标准占位符。 */
    public Map<String, Object> context(ThirdDownlinkMessage message, ThirdDeviceMapping device,
                                       ThirdEndpoint endpoint, ThirdControlMapping mapping) {
        Map<String, Object> context = new LinkedHashMap<>();
        addParams(context, JsyPullAdapter.parseExtra(endpoint == null ? null : endpoint.getExtraParams()));
        addParams(context, JsyPullAdapter.parseExtra(device == null ? null : device.getExtraParams()));
        addParams(context, JsyPullAdapter.parseExtra(mapping == null ? null : mapping.getExtraParams()));
        String externalId = message.getExternalDeviceId() == null || message.getExternalDeviceId().isEmpty()
                ? device == null ? null : device.getExternalDeviceId() : message.getExternalDeviceId();
        context.put("externalId", externalId);
        context.put("deviceCode", message.getDeviceCode());
        context.put("nodeCode", message.getNodeCode());
        context.put("gatewayCode", message.getGatewayCode());
        context.put("channel", message.getChannel() == null ? 1 : message.getChannel());
        context.put("action", message.getAction());
        context.put("value", message.getValue() == null ? 0 : message.getValue());
        context.put("eventId", message.getEventId());
        context.put("createdBy", message.getCreatedBy());
        return context;
    }

    private static void addParams(Map<String, Object> context, Map<String, Object> params) {
        params.forEach((key, value) -> {
            context.put(key, value);
            context.put("param:" + key, value);
        });
    }

    private String resolve(String token, Map<String, Object> context) {
        if (token.startsWith("value:")) {
            Object value = context.get("value");
            return value == null ? token.substring("value:".length()) : raw(value);
        }
        Object value = context.get(token);
        if (value == null && token.startsWith("param:")) {
            value = context.get(token.substring("param:".length()));
        }
        if (value == null) {
            return "null";
        }
        return raw(value);
    }

    private String raw(Object value) {
        if (value instanceof String) {
            return escape((String) value);
        }
        if (value instanceof Number || value instanceof Boolean) {
            return String.valueOf(value);
        }
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception e) {
            return escape(String.valueOf(value));
        }
    }

    /** 占位符外层引号由模板提供，这里只转义字符串内容。 */
    private static String escape(String value) {
        return value.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}
