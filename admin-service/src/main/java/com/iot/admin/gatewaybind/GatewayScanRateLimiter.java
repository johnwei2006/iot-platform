package com.iot.admin.gatewaybind;

import com.iot.admin.common.AppException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** 公开扫码端点限流：按来源 IP 与网关维度计数（Redis 固定窗口），Redis 故障 fail-open。 */
@Component
public class GatewayScanRateLimiter {

    private static final Logger log = LoggerFactory.getLogger(GatewayScanRateLimiter.class);
    private static final String KEY_PREFIX = "admin:gateway-scan:";

    private final StringRedisTemplate redis;
    private final boolean enabled;
    private final int maxPerIp;
    private final int maxPerGateway;
    private final long windowMs;

    public GatewayScanRateLimiter(StringRedisTemplate redis,
                                  @Value("${admin.gateway-scan.rate-limit.enabled:true}") boolean enabled,
                                  @Value("${admin.gateway-scan.rate-limit.max-per-ip:30}") int maxPerIp,
                                  @Value("${admin.gateway-scan.rate-limit.max-per-gateway:10}") int maxPerGateway,
                                  @Value("${admin.gateway-scan.rate-limit.window-ms:60000}") long windowMs) {
        this.redis = redis;
        this.enabled = enabled;
        this.maxPerIp = maxPerIp;
        this.maxPerGateway = maxPerGateway;
        this.windowMs = windowMs;
    }

    public void check(String ip, String gatewayCode) {
        if (!enabled) {
            return;
        }
        enforce("ip:" + (ip == null ? "unknown" : ip), maxPerIp);
        if (gatewayCode != null && !gatewayCode.trim().isEmpty()) {
            enforce("gw:" + gatewayCode.trim(), maxPerGateway);
        }
    }

    private void enforce(String dimension, int max) {
        long window = System.currentTimeMillis() / windowMs;
        String key = KEY_PREFIX + dimension + ":" + window;
        try {
            Long count = redis.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redis.expire(key, Duration.ofMillis(windowMs));
            }
            if (count != null && count > max) {
                throw AppException.rateLimited("扫码请求过于频繁，请稍后再试");
            }
        } catch (AppException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("Gateway scan rate limiter unavailable, failing open: {}", e.getMessage());
        }
    }
}
