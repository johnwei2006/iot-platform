package com.iot.platform.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.common.ApiResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * RBAC 拦截器：处理方法/类上标注 {@link RequireRoles} 或 {@link RequirePerm} 时校验
 * JwtFilter 写入的角色（request 属性 "roles"），不满足返回 403。
 * SUPER_ADMIN 为内置超管角色，恒通过（与 admin-service AdminRoleInterceptor 语义对齐）。
 * 非 Spring bean，由 WebMvcConfig 实例化（避免 @WebMvcTest 切片缺 bean）。
 *
 * <p>两种校验口径：
 * <ul>
 *   <li>{@link RequireRoles}：按角色名精确匹配（遗留角色名 ADMIN/OPERATOR 在现行角色体系中
 *       已不存在，实际只有超管能命中）；</li>
 *   <li>{@link RequirePerm}：按菜单权限点判定（角色 → menu_ids → sys_menu.perm），
 *       用于生产管理这类按菜单授权的功能。</li>
 * </ul>
 */
public class RoleInterceptor implements HandlerInterceptor {

    private static final Logger logger = LoggerFactory.getLogger(RoleInterceptor.class);

    private static final String ROLES_ATTRIBUTE = "roles";
    private static final String SUPER_ADMIN = "SUPER_ADMIN";

    private final ObjectMapper objectMapper = new ObjectMapper();

    /** 权限点判定器；为空时 @RequirePerm 一律拒绝（fail-closed）。 */
    private final AdminPermChecker permChecker;

    public RoleInterceptor() {
        this(null);
    }

    public RoleInterceptor(AdminPermChecker permChecker) {
        this.permChecker = permChecker;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                             Object handler) throws IOException {
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }
        HandlerMethod handlerMethod = (HandlerMethod) handler;
        Object raw = request.getAttribute(ROLES_ATTRIBUTE);
        List<?> roles = raw instanceof List ? (List<?>) raw : null;
        if (hasSuperAdmin(roles)) {
            return true;
        }
        RequirePerm requiredPerm = handlerMethod.getMethodAnnotation(RequirePerm.class);
        if (requiredPerm == null) {
            requiredPerm = handlerMethod.getBeanType().getAnnotation(RequirePerm.class);
        }
        if (requiredPerm != null) {
            if (permChecker != null && permChecker.hasAnyPerm(roles, Arrays.asList(requiredPerm.value()))) {
                return true;
            }
            logger.warn("Access denied for {} {}: required perms {} but has roles {}",
                    request.getMethod(), request.getRequestURI(),
                    Arrays.toString(requiredPerm.value()), roles);
            writeForbidden(response);
            return false;
        }
        RequireRoles required = handlerMethod.getMethodAnnotation(RequireRoles.class);
        if (required == null) {
            required = handlerMethod.getBeanType().getAnnotation(RequireRoles.class);
        }
        if (required == null) {
            return true;
        }
        if (roles != null) {
            for (String need : required.value()) {
                for (Object role : roles) {
                    if (need.equalsIgnoreCase(String.valueOf(role))) {
                        return true;
                    }
                }
            }
        }
        logger.warn("Access denied for {} {}: required roles {} but has {}",
                request.getMethod(), request.getRequestURI(),
                Arrays.toString(required.value()), roles);
        writeForbidden(response);
        return false;
    }

    private boolean hasSuperAdmin(List<?> roles) {
        if (roles == null) {
            return false;
        }
        for (Object role : roles) {
            if (SUPER_ADMIN.equalsIgnoreCase(String.valueOf(role))) {
                return true;
            }
        }
        return false;
    }

    private void writeForbidden(HttpServletResponse response) throws IOException {
        response.setStatus(403);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(
                ApiResponse.fail(403, "insufficient role")));
    }
}
