package com.iot.auth.session;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 定期清理过期会话行；注册表状态由 Redis 镜像与 expires_at 双重约束。 */
@Component
public class SessionCleanupTask {

    private static final Logger log = LoggerFactory.getLogger(SessionCleanupTask.class);

    private final SessionRegistryService registry;

    @Autowired
    public SessionCleanupTask(SessionRegistryService registry) {
        this.registry = registry;
    }

    @Scheduled(cron = "${auth.session-cleanup-cron:0 0 * * * *}")
    public void cleanup() {
        try {
            int removed = registry.cleanupExpired();
            if (removed > 0) {
                log.info("Expired token sessions removed: {}", removed);
            }
        } catch (Exception e) {
            log.warn("Token session cleanup failed: {}", e.getMessage());
        }
    }
}
