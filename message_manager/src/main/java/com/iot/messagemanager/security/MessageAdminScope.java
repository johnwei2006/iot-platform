package com.iot.messagemanager.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collection;

/** 消息管理端权限：所有监控/统计接口仅平台超管可访问。 */
@Component
public class MessageAdminScope {

    private static final String SUPER_ADMIN = "SUPER_ADMIN";

    public boolean isSuperAdmin(HttpServletRequest request) {
        Object roles = request.getAttribute("roles");
        if (roles instanceof Collection<?> collection) {
            return collection.stream()
                    .anyMatch(role -> SUPER_ADMIN.equalsIgnoreCase(String.valueOf(role)));
        }
        return false;
    }

    public void requireSuperAdmin(HttpServletRequest request) {
        if (!isSuperAdmin(request)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅超级管理员可访问消息管理");
        }
    }
}
