package com.iot.auth.audit;

import com.iot.auth.mapper.AuthEventMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/** 认证审计：关键认证事件异步写 MySQL sys_auth_event；写入失败仅告警，不影响主流程。 */
@Service
public class AuditService {

    public static final String LOGIN_SUCCESS = "LOGIN_SUCCESS";
    public static final String LOGIN_FAILED = "LOGIN_FAILED";
    public static final String RATE_LIMITED = "RATE_LIMITED";
    public static final String LOGOUT = "LOGOUT";
    public static final String REVOKE_ALL = "REVOKE_ALL";
    public static final String REFRESH_REUSE = "REFRESH_REUSE";
    public static final String SSO_EXCHANGE = "SSO_EXCHANGE";
    public static final String USER_DELETED = "USER_DELETED";

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private static final long WARN_INTERVAL_MS = 60_000L;

    private final AuthEventMapper mapper;
    private final AtomicLong lastWarnAt = new AtomicLong(0L);

    @Autowired
    public AuditService(AuthEventMapper mapper) {
        this.mapper = mapper;
    }

    @Async("auditExecutor")
    public void record(String type, String userId, String username, String clientId, String ip, String detail) {
        try {
            AuthEvent event = new AuthEvent();
            event.setId(UUID.randomUUID().toString());
            event.setType(type);
            event.setUserId(userId);
            event.setUsername(username);
            event.setClientId(clientId);
            event.setIp(ip);
            event.setDetail(detail);
            mapper.insert(event);
        } catch (Exception e) {
            warnLimited(type, userId, e);
        }
    }

    /** 审计失败日志限频，避免高并发失败时刷屏；不记录密码/token/完整请求体。 */
    private void warnLimited(String type, String userId, Exception e) {
        long now = System.currentTimeMillis();
        long previous = lastWarnAt.get();
        if (now - previous >= WARN_INTERVAL_MS && lastWarnAt.compareAndSet(previous, now)) {
            log.warn("Failed to persist audit event type={} userId={}: {}", type, userId, e.getMessage());
        }
    }
}
