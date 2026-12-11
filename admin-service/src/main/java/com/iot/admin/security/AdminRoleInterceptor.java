package com.iot.admin.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.admin.common.ApiResponse;
import com.iot.admin.role.Role;
import com.iot.admin.role.RoleRepository;
import com.iot.admin.role.RoleService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * RBAC 拦截器：处理方法/类上标注 {@link RequireRoles} 时校验 JwtAuthFilter
 * 写入的角色（request 属性 roles）；SUPER_ADMIN 恒通过。
 * 机构管理员（ORG_ADMIN）按 org_code 判定：持有的角色必须归属本人机构
 * （sys_role.org_code = 用户机构）且为该机构的管理员角色。
 */
@Component
public class AdminRoleInterceptor implements HandlerInterceptor {

    private static final Logger logger = LoggerFactory.getLogger(AdminRoleInterceptor.class);
    private static final String ROLES_ATTRIBUTE = "roles";
    private static final String ORG_ATTRIBUTE = "org";
    private static final String SUPER_ADMIN_ATTRIBUTE = "superAdmin";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RoleRepository roleRepository;

    public AdminRoleInterceptor(RoleRepository roleRepository) {
        this.roleRepository = roleRepository;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        if (!(handler instanceof HandlerMethod)) {
            return true;
        }
        HandlerMethod handlerMethod = (HandlerMethod) handler;
        RequireRoles required = handlerMethod.getMethodAnnotation(RequireRoles.class);
        if (required == null) {
            required = handlerMethod.getBeanType().getAnnotation(RequireRoles.class);
        }
        if (required == null) {
            return true;
        }
        Object superRaw = request.getAttribute(SUPER_ADMIN_ATTRIBUTE);
        if (Boolean.TRUE.equals(superRaw)) {
            return true;
        }
        Object raw = request.getAttribute(ROLES_ATTRIBUTE);
        List<?> roles = raw instanceof List ? (List<?>) raw : null;
        String userOrg = (String) request.getAttribute(ORG_ATTRIBUTE);
        if (roles != null) {
            for (String need : required.value()) {
                for (Object role : roles) {
                    if (roleMatches(need, String.valueOf(role), userOrg)) {
                        return true;
                    }
                }
            }
        }
        logger.warn("Admin access denied for {} {}: required {} but has {}",
                request.getMethod(), request.getRequestURI(),
                Arrays.toString(required.value()), roles);
        writeForbidden(response);
        return false;
    }

    /**
     * 角色匹配：精确（忽略大小写）命中即可；
     * ORG_ADMIN 要求按 org_code 判定——角色必须归属用户本人机构（org_code 一致）
     * 且为机构管理员角色（ORG_ADMIN_<机构编码>，见 RoleService.syncOrgAdminRole）。
     * 防止持有他机构管理员角色或普通机构角色时越权命中。
     */
    private boolean roleMatches(String need, String have, String userOrg) {
        if (need.equalsIgnoreCase(have)) {
            return true;
        }
        if (!RoleService.ROLE_ORG_ADMIN.equalsIgnoreCase(need) || userOrg == null) {
            return false;
        }
        Optional<Role> role = roleRepository.findByCode(have);
        return role.isPresent()
                && userOrg.equals(role.get().getOrgCode())
                && role.get().getCode() != null
                && role.get().getCode().toUpperCase().startsWith(RoleService.ORG_ADMIN_ROLE_PREFIX);
    }

    private void writeForbidden(HttpServletResponse response) throws IOException {
        response.setStatus(403);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(
                ApiResponse.fail(403, "insufficient role")));
    }
}
