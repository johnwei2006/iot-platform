package com.iot.admin.gatewaybind;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 网关绑定短码解析（与 platform_java 共享 Redis）：scene=g=<8位token> → 真实 gatewayCode；
 * 非短码（旧 H5 二维码里的真实编码）原样返回，保证存量二维码可用。
 */
@Component
public class GatewayBindTokenResolver {

    public static final String KEY_PREFIX = "iot:gateway-bind-token:";

    private final StringRedisTemplate redis;

    public GatewayBindTokenResolver(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public String resolve(String value) {
        if (value == null || value.trim().isEmpty()) {
            return value;
        }
        String input = value.trim();
        if (!input.matches("[0-9a-f]{8}")) {
            return input;
        }
        try {
            String mapped = redis.opsForValue().get(KEY_PREFIX + input);
            return mapped == null || mapped.isEmpty() ? input : mapped;
        } catch (RuntimeException e) {
            // Redis 故障时不阻断存量真实编码流程；短码会按未知网关处理
            return input;
        }
    }
}
