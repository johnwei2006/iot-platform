package com.iot.messagemanager.channel;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 把统一的 templateParams 渲染成微信模板消息 data 结构。 */
public final class TemplateRenderer {

    public static final String DEFAULT_COLOR = "#173177";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private TemplateRenderer() {
    }

    /**
     * 优先使用 params.data 数组（兼容旧 pushMsg）；否则按 first/title、remark/remarkVal、
     * keywordN、其余字段顺序生成 keyword1..N。
     */
    public static Map<String, Object> wechatData(Map<String, Object> params, boolean withColor) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (params == null || params.isEmpty()) {
            return result;
        }
        Object data = params.get("data");
        if (data instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                Object item = list.get(i);
                Map<String, Object> entry = item instanceof Map<?, ?> map ? cast(map) : Map.of("val", item);
                result.put("keyword" + (i + 1), valueNode(entry, null, withColor));
            }
            putIfPresent(result, "first", params.get("first"), params.get("title"), withColor);
            putIfPresent(result, "remark", params.get("remark"), params.get("remarkVal"), withColor);
            return result;
        }

        putIfPresent(result, "first", params.get("first"), params.get("title"), withColor);
        putIfPresent(result, "remark", params.get("remark"), params.get("remarkVal"), withColor);

        int index = 1;
        for (Map.Entry<String, Object> entry : params.entrySet().stream()
                .sorted(Map.Entry.comparingByKey()).toList()) {
            String key = entry.getKey();
            if (key.startsWith("keyword")) {
                putIfPresent(result, key, entry.getValue(), null, withColor);
                continue;
            }
            if (key.equals("first") || key.equals("title") || key.equals("remark") || key.equals("remarkVal")) {
                continue;
            }
            while (result.containsKey("keyword" + index)) {
                index++;
            }
            result.put("keyword" + index++, valueNode(entry.getValue(), null, withColor));
        }
        return result;
    }

    /** 从模板 param_schema JSON 中读取 url / page / titlePrefix。 */
    public static String schemaValue(String paramSchema, String key) {
        if (paramSchema == null || paramSchema.isBlank()) {
            return null;
        }
        try {
            Object value = MAPPER.readValue(paramSchema, Map.class).get(key);
            return value == null ? null : String.valueOf(value);
        } catch (Exception e) {
            return null;
        }
    }

    private static void putIfPresent(Map<String, Object> target, String key, Object primary,
                                     Object fallback, boolean withColor) {
        Object value = primary != null ? primary : fallback;
        if (value != null) {
            target.put(key, valueNode(value, null, withColor));
        }
    }

    private static Map<String, Object> valueNode(Object value, Object fallback, boolean withColor) {
        Object actual = value != null ? value : fallback;
        Map<String, Object> node = new LinkedHashMap<>();
        if (actual instanceof Map<?, ?> map && map.get("val") != null) {
            node.put("value", String.valueOf(map.get("val")));
            if (withColor) node.put("color", map.get("color") == null ? DEFAULT_COLOR : map.get("color"));
            return node;
        }
        node.put("value", String.valueOf(actual == null ? "" : actual));
        if (withColor) node.put("color", DEFAULT_COLOR);
        return node;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Map<?, ?> map) {
        return (Map<String, Object>) map;
    }
}
