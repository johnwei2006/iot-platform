package com.iot.admin.gatewaybind;

import com.iot.admin.common.AppException;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 公开扫码端点的防枚举与限流：短码解析、IP/网关维度计数、fail-open。 */
public class GatewayBindSecurityTest {

    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> ops = mock(ValueOperations.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);

    public GatewayBindSecurityTest() {
        when(redis.opsForValue()).thenReturn(ops);
    }

    @Test
    public void resolverMapsTokenToRealCodeAndKeepsLegacyCode() {
        StringRedisTemplate localRedis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> localOps = mock(ValueOperations.class);
        when(localRedis.opsForValue()).thenReturn(localOps);
        when(localOps.get("iot:gateway-bind-token:a1b2c3d4")).thenReturn("30261127001");

        GatewayBindTokenResolver resolver = new GatewayBindTokenResolver(localRedis);
        assertEquals("30261127001", resolver.resolve("a1b2c3d4"));
        assertEquals("30261127001", resolver.resolve(" 30261127001 "));
        assertEquals("deadbeef", resolver.resolve("deadbeef")); // 未映射短码原样返回
    }

    @Test
    public void resolverFailsOpenOnRedisError() {
        when(ops.get(anyString())).thenThrow(new RuntimeException("redis down"));
        GatewayBindTokenResolver resolver = new GatewayBindTokenResolver(redis);
        assertEquals("a1b2c3d4", resolver.resolve("a1b2c3d4"));
    }

    @Test
    public void limiterRejectsAboveIpLimit() {
        GatewayScanRateLimiter limiter = new GatewayScanRateLimiter(redis, true, 2, 10, 60000);
        when(ops.increment(startsWith("admin:gateway-scan:ip:"))).thenReturn(1L, 2L, 3L);
        when(ops.increment(startsWith("admin:gateway-scan:gw:"))).thenReturn(1L, 1L, 1L);

        limiter.check("1.2.3.4", "GW0001");
        limiter.check("1.2.3.4", "GW0001");
        assertThrows(AppException.class, () -> limiter.check("1.2.3.4", "GW0001"));
    }

    @Test
    public void limiterRejectsAboveGatewayLimit() {
        GatewayScanRateLimiter limiter = new GatewayScanRateLimiter(redis, true, 100, 1, 60000);
        when(ops.increment(startsWith("admin:gateway-scan:ip:"))).thenReturn(1L, 2L);
        when(ops.increment(startsWith("admin:gateway-scan:gw:"))).thenReturn(1L, 2L);

        limiter.check("1.2.3.4", "GW0001");  // ip=1, gw=1
        assertThrows(AppException.class, () -> limiter.check("5.6.7.8", "GW0001")); // ip=2, gw=2
    }

    @Test
    public void limiterDisabledDoesNotTouchRedis() {
        GatewayScanRateLimiter limiter = new GatewayScanRateLimiter(redis, false, 1, 1, 60000);
        limiter.check("1.2.3.4", "GW0001");
        verify(ops, never()).increment(anyString());
    }

    @Test
    public void limiterFailsOpenOnRedisError() {
        GatewayScanRateLimiter limiter = new GatewayScanRateLimiter(redis, true, 1, 1, 60000);
        when(ops.increment(anyString())).thenThrow(new RuntimeException("redis down"));
        assertDoesNotThrow(() -> limiter.check("1.2.3.4", "GW0001"));
    }
}
