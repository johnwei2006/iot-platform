package com.iot.platform.security;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 网关绑定短码：8 位 hex、随机且只把短码写进小程序码 scene。 */
public class GatewayBindTokenServiceTest {

    @Test
    @SuppressWarnings("unchecked")
    public void issueGeneratesHexTokenAndStoresOnlyTokenMappingInRedis() {
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenReturn(ops);
        GatewayBindTokenService service = new GatewayBindTokenService(redis);

        Set<String> tokens = new HashSet<>();
        for (int i = 0; i < 20; i++) {
            String token = service.issue("GW0001");
            assertTrue(token.matches("[0-9a-f]{8}"));
            assertTrue(tokens.add(token));
            verify(ops).set(eq("iot:gateway-bind-token:" + token), eq("GW0001"),
                    eq(365L), eq(TimeUnit.DAYS));
        }
        assertEquals(20, tokens.size());
    }
}
