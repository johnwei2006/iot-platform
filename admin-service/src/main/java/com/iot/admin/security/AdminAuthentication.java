package com.iot.admin.security;

import java.util.List;

/** JWT 验签后的管理员身份（含机构声明）。 */
public class AdminAuthentication {

    private final String subject;
    private final String clientId;
    private final List<String> roles;
    private final long tokenVersion;
    private final String jti;
    private final String orgCode;

    public AdminAuthentication(String subject, String clientId, List<String> roles,
                               long tokenVersion, String jti, String orgCode) {
        this.subject = subject;
        this.clientId = clientId;
        this.roles = roles;
        this.tokenVersion = tokenVersion;
        this.jti = jti;
        this.orgCode = orgCode;
    }

    public String getSubject() { return subject; }
    public String getClientId() { return clientId; }
    public List<String> getRoles() { return roles; }
    public long getTokenVersion() { return tokenVersion; }
    public String getJti() { return jti; }
    public String getOrgCode() { return orgCode; }

    /** 是否为内置超级管理员。 */
    public boolean isSuperAdmin() {
        return roles != null && roles.contains("SUPER_ADMIN");
    }
}
