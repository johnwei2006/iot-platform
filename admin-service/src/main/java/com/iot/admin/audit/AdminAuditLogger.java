package com.iot.admin.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 管理端写操作审计日志：只接收安全摘要，禁止传入密码、令牌、Cookie 或完整请求体。
 */
public final class AdminAuditLogger {

    private static final Logger log = LoggerFactory.getLogger(AdminAuditLogger.class);

    private AdminAuditLogger() {
    }

    public static void success(HttpServletRequest request, String action, String target, String detail) {
        log.info("Admin write success: action={} actor={} method={} path={} target={} detail={}",
                action, actor(request),
                request == null ? "-" : request.getMethod(),
                request == null ? "-" : request.getRequestURI(),
                target, detail);
    }

    private static String actor(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        Object subject = request.getAttribute("subject");
        return subject == null ? "unknown" : subject.toString();
    }
}
