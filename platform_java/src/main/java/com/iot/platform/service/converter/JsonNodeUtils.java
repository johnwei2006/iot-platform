package com.iot.platform.service.converter;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** 结构化业务字段的读取辅助：统一处理 null、数字、字符串与固定长度 string 的 \\0 填充。 */
public final class JsonNodeUtils {

    private JsonNodeUtils() {
    }

    public static String text(JsonNode node) {
        if (node == null || node.isNull()) {
            return "";
        }
        return clean(node.isTextual() ? node.asText() : node.toString());
    }

    public static String text(String value) {
        return value == null ? "" : clean(value);
    }

    /** 协议 time6 对象（year/month/date/hour/minute/second）转 Date，失败返回 null。 */
    public static Date time6Date(JsonNode node) {
        if (node == null || !node.isObject()) {
            return null;
        }
        Integer year = intOf(node.get("year"));
        Integer month = intOf(node.get("month"));
        Integer date = intOf(node.get("date"));
        Integer hour = intOf(node.get("hour"));
        Integer minute = intOf(node.get("minute"));
        Integer second = intOf(node.get("second"));
        if (year == null || month == null || date == null
                || hour == null || minute == null || second == null) {
            return null;
        }
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.setLenient(false);
        try {
            int fullYear = year >= 100 ? year : 2000 + year;
            calendar.set(fullYear, month - 1, date, hour, minute, second);
            return calendar.getTime();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** 协议 time3 对象（hour/minute/second）转 HH:mm:ss，失败返回 null。 */
    public static String time3Text(JsonNode node) {
        if (node == null || !node.isObject()) {
            return null;
        }
        Integer hour = intOf(node.get("hour"));
        Integer minute = intOf(node.get("minute"));
        Integer second = intOf(node.get("second"));
        if (hour == null || minute == null || second == null) {
            return null;
        }
        return String.format(Locale.ROOT, "%02d:%02d:%02d", hour, minute, second);
    }

    private static Integer intOf(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.asInt();
        }
        String text = text(node);
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String clean(String value) {
        return value.trim().replaceAll("\u0000+$", "");
    }
}
