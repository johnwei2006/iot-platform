package com.iot.admin.common;

import jakarta.servlet.http.HttpServletRequest;

/** 客户端 IP 提取：优先 X-Forwarded-For 首段（nginx 反代场景），否则 remoteAddr。 */
public final class IpUtil {

    private IpUtil() {
    }

    public static String clientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.trim().isEmpty()) {
            int comma = forwarded.indexOf(',');
            String first = (comma > 0 ? forwarded.substring(0, comma) : forwarded).trim();
            if (!first.isEmpty()) {
                return first;
            }
        }
        return request.getRemoteAddr();
    }

    /** 私网/回环地址不查归属地。 */
    public static boolean isGlobal(String ip) {
        if (ip == null || ip.trim().isEmpty()) {
            return false;
        }
        String value = ip.trim();
        boolean private172 = false;
        if (value.startsWith("172.")) {
            String[] parts = value.split("\\.");
            if (parts.length > 1) {
                try {
                    int second = Integer.parseInt(parts[1]);
                    private172 = second >= 16 && second <= 31;
                } catch (NumberFormatException ignored) {
                    private172 = true;
                }
            }
        }
        return !value.startsWith("127.") && !value.startsWith("10.")
                && !value.startsWith("192.168.") && !value.startsWith("169.254.")
                && !private172 && !value.equalsIgnoreCase("::1") && !value.startsWith("fe80:");
    }
}
