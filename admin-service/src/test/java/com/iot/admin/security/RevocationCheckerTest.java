package com.iot.admin.security;

import com.iot.admin.common.AppException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RevocationCheckerTest {

    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> valueOperations;

    private RevocationChecker checker;

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(valueOperations);
        checker = new RevocationChecker(redis, true, "auth:", 15_000L, true, false);
    }

    private AdminAuthentication auth(String jti, long version) {
        return new AdminAuthentication("u1", "web", Arrays.asList("SUPER_ADMIN"),
                version, jti, "000001", java.util.Collections.emptyMap());
    }

    @Test
    void missingSessionAllowedDuringGrace() {
        when(redis.hasKey("auth:blacklist:jti-grace")).thenReturn(false);

        checker.check(auth("jti-grace", 1L));
    }

    @Test
    void missingSessionRejectedWhenRequired() {
        RevocationChecker strict = new RevocationChecker(redis, true, "auth:", 15_000L, true, true);
        when(redis.hasKey("auth:blacklist:jti-strict")).thenReturn(false);

        try {
            strict.check(auth("jti-strict", 1L));
            fail("missing session should be rejected in enforce mode");
        } catch (AppException e) {
            assertEquals(401, e.getResultCode().getCode());
        }
    }

    @Test
    void sessionVersionMismatchRejected() {
        when(redis.hasKey("auth:blacklist:jti-ver")).thenReturn(false);
        when(valueOperations.get("auth:session:jti-ver")).thenReturn("u1|2|ACTIVE");

        try {
            checker.check(auth("jti-ver", 1L));
            fail("stale session should be rejected");
        } catch (AppException e) {
            assertEquals(401, e.getResultCode().getCode());
        }
    }
}
