package com.iot.auth.internal;

import com.iot.auth.audit.AuditService;
import com.iot.auth.identity.User;
import com.iot.auth.identity.UserRepository;
import com.iot.auth.session.SessionRegistryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InternalUserServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private StringRedisTemplate redis;
    @Mock private AuditService auditService;
    @Mock private SessionRegistryService sessionRegistry;

    private InternalUserService service;

    @BeforeEach
    void setUp() {
        service = new InternalUserService(userRepository, redis, auditService, sessionRegistry);
    }

    @Test
    void createCarriesCreateSourceIntoSummary() {
        when(userRepository.findByUsername("orgadmin002")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        InternalUserService.UserSummary summary = service.create("orgadmin002", "12345678",
                List.of("ORG_ADMIN_000002"), null, null, "sysadmin", "SUPER_ADMIN");

        assertEquals("sysadmin", summary.getCreateBy());
        assertEquals("SUPER_ADMIN", summary.getCreateSource());
    }

    @Test
    void deleteRevokesSessionsAndPhysicallyRemovesUser() {
        User user = new User();
        user.setId("u1");
        user.setUsername("operator001");
        when(userRepository.findById("u1")).thenReturn(Optional.of(user));

        service.delete("u1");

        InOrder order = inOrder(sessionRegistry, redis, userRepository, auditService);
        order.verify(sessionRegistry).revokeAll("u1", "USER_DELETED");
        order.verify(redis).delete("auth:userver:u1");
        order.verify(userRepository).deleteById("u1");
        order.verify(auditService).record(eq(AuditService.USER_DELETED), eq("u1"), eq("operator001"),
                eq("admin_service"), isNull(), anyString());
    }
}
