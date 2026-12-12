package com.iot.platform.controller;

import com.iot.platform.security.OrgScope;
import jakarta.servlet.http.HttpServletRequest;

/**
 * JWT 身份上下文（JwtFilter 写入的 request 属性）。
 *
 * <p>机构可见范围统一由 {@link OrgScope} 解析，此处只做一次委托，避免各 Controller 重复解析 roles。
 */
public final class ScopeContexts {

    public final String subject;
    public final String orgCode;

    private final OrgScope scope;

    private ScopeContexts(String subject, OrgScope scope) {
        this.subject = subject;
        this.scope = scope;
        this.orgCode = scope.orgCode();
    }

    public static ScopeContexts of(HttpServletRequest request) {
        return new ScopeContexts((String) request.getAttribute("subject"), OrgScope.of(request));
    }

    /** 是否超级管理员（不受机构过滤约束）。 */
    public boolean isSuperAdmin() {
        return scope.isSuperAdmin();
    }

    /** 机构可见前缀：超管为 null（不限机构），其余为机构码（空串表示无可见范围）。 */
    public String orgPrefix() {
        return scope.orgPrefix();
    }

    /** 实体归属是否可见（超管恒可见；其余按机构前缀匹配）。 */
    public boolean canAccess(String entityOrgCode) {
        return scope.canAccess(entityOrgCode);
    }
}
