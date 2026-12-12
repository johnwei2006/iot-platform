package com.iot.admin.audit;

import com.iot.admin.mapper.AdminAuditLogMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** 审计落库：审计失败只告警，不影响业务写操作。 */
@Component
public class AdminAuditLogStore {

    private static final Logger log = LoggerFactory.getLogger(AdminAuditLogStore.class);

    private final AdminAuditLogMapper mapper;

    public AdminAuditLogStore(AdminAuditLogMapper mapper) {
        this.mapper = mapper;
    }

    @PostConstruct
    public void register() {
        AdminAuditLogger.setSink(this::record);
    }

    public void record(String actor, String action, String target, String detail,
                       String method, String path, String result) {
        try {
            AdminAuditLog entry = new AdminAuditLog();
            entry.setId(UUID.randomUUID().toString());
            entry.setActor(actor);
            entry.setAction(action);
            entry.setTarget(target == null ? "" : target);
            entry.setDetail(detail == null ? "" : detail);
            entry.setMethod(method);
            entry.setPath(path);
            entry.setResult(result);
            mapper.insert(entry);
        } catch (RuntimeException e) {
            log.warn("Admin audit persist failed: action={} actor={} reason={}", action, actor, e.getMessage());
        }
    }
}
