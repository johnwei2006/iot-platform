package com.iot.platform.security;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.concurrent.TimeUnit;

/**
 * 网关绑定小程序码的不可猜测短码：scene=g=<8位随机码>，Redis 映射到真实 gatewayCode。
 * 防止顺序网关编码被枚举抢占；H5 二维码回退路径仍使用真实编码（兼容存量）。
 * 与 admin-service 共享 Redis，键前缀必须双方一致。
 */
@Component
public class GatewayBindTokenService {

    public static final String KEY_PREFIX = "iot:gateway-bind-token:";
    private static final long TTL_DAYS = 365;

    private final StringRedisTemplate redis;
    private final SecureRandom secureRandom = new SecureRandom();
    private static final char[] ALPHABET = "0123456789abcdef".toCharArray();

    public GatewayBindTokenService(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** 为网关生成新的绑定短码（每次生成二维码轮换，旧码仍可在有效期内使用）。 */
    public String issue(String gatewayCode) {
        String token = randomToken();
        redis.opsForValue().set(KEY_PREFIX + token, gatewayCode, TTL_DAYS, TimeUnit.DAYS);
        return token;
    }

    private String randomToken() {
        StringBuilder sb = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            sb.append(ALPHABET[secureRandom.nextInt(ALPHABET.length)]);
        }
        return sb.toString();
    }
}
