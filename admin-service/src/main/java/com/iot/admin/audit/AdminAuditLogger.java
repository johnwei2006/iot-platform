package com.iot.admin.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 管理端写操作审计日志：只接收安全摘要，禁止传入密码、令牌、Cookie 或完整请求体。
 * 同时写 slf4j 与 {@link AdminAuditLogStore}（由 Spring 启动时注册 sink；单测无 Spring 时仅日志）。
 */
public final class AdminAuditLogger {

    private static final Logger log = LoggerFactory.getLogger(AdminAuditLogger.class);

    /** 审计落库 sink；由 AdminAuditLogStore 在 @PostConstruct 时注册。 */
    private static AuditSink sink;

    private AdminAuditLogger() {
    }

    public interface AuditSink {
        void record(String actor, String action, String target, String detail,
                    String method, String path, String result);
    }

    public static void setSink(AuditSink auditSink) {
        sink = auditSink;
    }

    public static void success(HttpServletRequest request, String action, String target, String detail) {
        write(actor(request), action, target, detail,
                request == null ? "-" : request.getMethod(),
                request == null ? "-" : request.getRequestURI());
    }

    /** 无 HTTP 请求的公开端点（微信扫码开通）审计：actor 传 wechat:<脱敏openid>。 */
    public static void success(String actor, String action, String target, String detail) {
        write(actor, action, target, detail, "POST", "gateway-bind");
    }

    private static void write(String actor, String action, String target, String detail,
                              String method, String path) {
        log.info("Admin write success: action={} actor={} method={} path={} target={} detail={}",
                action, actor, method, path, target, detail);
        AuditSink current = sink;
        if (current != null) {
            current.record(actor, action, target, detail, method, path, "SUCCESS");
        }
    }

    private static String actor(HttpServletRequest request) {
        if (request == null) {
            return "unknown";
        }
        Object subject = request.getAttribute("subject");
        return subject == null ? "unknown" : subject.toString();
    }
}
