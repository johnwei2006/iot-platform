package com.iot.auth.session;

import com.iot.auth.config.AuthProperties;
import com.iot.auth.mapper.UserTokenSessionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.Date;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SessionRegistryServiceTest {

    @Mock
    private UserTokenSessionMapper mapper;
    @Mock
    private StringRedisTemplate redis;
    @Mock
    private ValueOperations<String, String> valueOperations;

    private SessionRegistryService service;

    @BeforeEach
    void setUp() {
        AuthProperties properties = new AuthProperties();
        properties.setRedisPrefix("auth:");
        when(redis.opsForValue()).thenReturn(valueOperations);
        service = new SessionRegistryService(mapper, redis, properties);
    }

    @Test
    void registerWritesRowAndMirror() {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + 60_000L);

        service.register("jti-1", "u1", "alice", "000001", "web", "dev-1",
                3L, "10.0.0.1", now, expiry);

        ArgumentCaptor<UserTokenSession> row = ArgumentCaptor.forClass(UserTokenSession.class);
        verify(mapper).insert(row.capture());
        assertEquals("jti-1", row.getValue().getId());
        assertEquals("ACTIVE", row.getValue().getStatus());
        assertEquals(now, row.getValue().getLastSeenAt());

        verify(valueOperations).set(eq("auth:session:jti-1"), eq("u1|3|ACTIVE"),
                anyLong(), eq(TimeUnit.MILLISECONDS));
    }

    @Test
    void isActiveChecksVersionAndMissingKeys() {
        when(valueOperations.get("auth:session:jti-1")).thenReturn("u1|3|ACTIVE");
        when(valueOperations.get("auth:session:jti-2")).thenReturn(null);
        when(valueOperations.get("auth:session:jti-3")).thenReturn("u1|2|ACTIVE");

        assertEquals(SessionRegistryService.SessionState.ACTIVE, service.isActive("jti-1", "u1", 3L));
        assertEquals(SessionRegistryService.SessionState.MISSING, service.isActive("jti-2", "u1", 3L));
        assertEquals(SessionRegistryService.SessionState.MISMATCH, service.isActive("jti-3", "u1", 3L));
    }

    @Test
    void revokeMarksRowDeletesMirrorAndBlacklists() {
        UserTokenSession row = new UserTokenSession();
        row.setId("jti-1");
        row.setUserId("u1");
        row.setExpiresAt(new Date(System.currentTimeMillis() + 60_000L));
        when(mapper.selectById("jti-1")).thenReturn(row);

        service.revoke("jti-1", "ADMIN_SESSION_REVOKE");

        verify(mapper).revoke(eq("jti-1"), eq("ADMIN_SESSION_REVOKE"), any(Date.class));
        verify(redis).delete("auth:session:jti-1");
        verify(valueOperations).set(eq("auth:blacklist:jti-1"), eq("1"),
                anyLong(), eq(TimeUnit.MILLISECONDS));
    }

    @Test
    void touchAndCleanupDelegateToMapper() {
        service.touch("jti-1");
        service.cleanupExpired();

        verify(mapper).touch(eq("jti-1"), any(Date.class));
        verify(mapper).deleteExpired(any(Date.class));
    }
}
