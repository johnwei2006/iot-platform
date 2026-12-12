package com.iot.platform.security;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 机构数据范围：依据 JWT 声明（roles / org）解析当前请求可见的机构范围。
 *
 * <p>语义：
 * <ul>
 *   <li>{@code SUPER_ADMIN}：完全豁免，可见全平台数据（{@link #orgPrefix()} 返回 null 表示不限机构）；</li>
 *   <li>机构用户：可见范围 = 本机构及下级机构（机构码 6-2-2 层级，前缀匹配，与 admin-service 同款）；</li>
 *   <li>账号未绑定机构（org 为空串）：可见范围为空 —— fail-closed，
 *       避免 {@code LIKE ''%'} 退化为全量查询造成静默泄漏。</li>
 * </ul>
 *
 * <p>数据来源为 {@link JwtFilter} 写入的 request 属性，角色语义与 {@link RoleInterceptor} 对齐。
 * 不引入 ThreadLocal：沿用 platform_java 既有的"从 request 取"的上下文范式。
 */
public final class OrgScope {

    /** 超管角色标识（与 {@link RoleInterceptor} 一致）。 */
    public static final String SUPER_ADMIN_ROLE = "SUPER_ADMIN";

    private static final String ROLES_ATTRIBUTE = "roles";
    private static final String ORG_ATTRIBUTE = "org";

    private final boolean superAdmin;
    private final String orgCode;

    private OrgScope(boolean superAdmin, String orgCode) {
        this.superAdmin = superAdmin;
        this.orgCode = orgCode;
    }

    /** 从 JwtFilter 写入的 request 属性解析机构范围。 */
    public static OrgScope of(HttpServletRequest request) {
        return of(request.getAttribute(ROLES_ATTRIBUTE), request.getAttribute(ORG_ATTRIBUTE));
    }

    /**
     * 从角色声明与机构码解析机构范围。
     *
     * @param roles 角色声明，通常为 {@code List<String>}；也接受逗号分隔字符串
     * @param org   机构码；null 视为未绑定机构（空串）
     */
    public static OrgScope of(Object roles, Object org) {
        return new OrgScope(hasSuperAdmin(roles), normalize(org));
    }

    private static boolean hasSuperAdmin(Object roles) {
        if (roles instanceof Iterable<?> iterable) {
            for (Object role : iterable) {
                if (isSuperAdminRole(role)) {
                    return true;
                }
            }
            return false;
        }
        if (roles instanceof String text) {
            for (String part : text.split(",")) {
                if (isSuperAdminRole(part)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isSuperAdminRole(Object role) {
        return role != null && SUPER_ADMIN_ROLE.equalsIgnoreCase(String.valueOf(role).trim());
    }

    /** 机构码归一化：null 视为空串（账号未绑定机构）。 */
    private static String normalize(Object org) {
        if (org == null) {
            return "";
        }
        return String.valueOf(org).trim();
    }

    /** 是否超级管理员（完全豁免机构过滤）。 */
    public boolean isSuperAdmin() {
        return superAdmin;
    }

    /** 账号归属机构码；未绑定机构时为空串。 */
    public String orgCode() {
        return orgCode;
    }

    /**
     * 机构可见前缀（用于 SQL 的 {@code LIKE 'prefix%'}）。
     *
     * @return 超管返回 {@code null}（不限机构）；其余返回机构码，空串表示无可见范围
     */
    public String orgPrefix() {
        return superAdmin ? null : orgCode;
    }

    /** 是否需要按机构过滤：非超管一律需要（未绑定机构时过滤结果为空）。 */
    public boolean applies() {
        return !superAdmin;
    }

    /**
     * 实体归属是否可见：超管恒可见；其余要求实体归属非空且落在本机构前缀下（含下级机构）。
     *
     * <p>实体未分配机构（{@code org_code} 为空或 null）时非超管不可见 —— 未分配不属于任何机构。
     */
    public boolean canAccess(String entityOrgCode) {
        if (superAdmin) {
            return true;
        }
        if (orgCode.isEmpty() || entityOrgCode == null) {
            return false;
        }
        String owner = entityOrgCode.trim();
        return !owner.isEmpty() && owner.startsWith(orgCode);
    }
}
