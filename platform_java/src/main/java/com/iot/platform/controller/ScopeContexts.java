package com.iot.platform.controller;

import jakarta.servlet.http.HttpServletRequest;

/** JWT 身份上下文（JwtFilter 写入的 request 属性）。 */
public final class ScopeContexts {

    public final String subject;
    public final String orgCode;

    private ScopeContexts(String subject, String orgCode) {
        this.subject = subject;
        this.orgCode = orgCode;
    }

    public static ScopeContexts of(HttpServletRequest request) {
        return new ScopeContexts(
                (String) request.getAttribute("subject"),
                (String) request.getAttribute("org"));
    }
}
