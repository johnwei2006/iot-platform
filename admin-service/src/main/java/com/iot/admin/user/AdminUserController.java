package com.iot.admin.user;

import com.iot.admin.audit.AdminAuditLogger;
import com.iot.admin.common.ApiResponse;
import com.iot.admin.common.AppException;
import com.iot.admin.internal.AuthInternalClient;
import com.iot.admin.internal.AuthInternalClient.UserSummary;
import com.iot.admin.org.CreatorOrgResolver;
import com.iot.admin.org.Org;
import com.iot.admin.org.OrgRepository;
import com.iot.admin.role.Role;
import com.iot.admin.role.RoleService;
import com.iot.admin.security.RequireRoles;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 用户管理：平台超管管理全部账号；机构管理员仅管理本机构及下级用户，
 * 且不能授予 SUPER_ADMIN 或跨机构分配。凭证由 auth-service 唯一持有，
 * admin-service 经 HMAC 内部 API 代理增改，并负责机构归属与角色分配。
 */
@RestController
@RequestMapping("/api/admin/users")
@RequireRoles({"SUPER_ADMIN", "ORG_ADMIN"})
public class AdminUserController {

    private final AuthInternalClient authClient;
    private final RoleService roleService;
    private final OrgRepository orgRepository;
    private final CreatorOrgResolver creatorOrgResolver;

    @Autowired
    public AdminUserController(AuthInternalClient authClient, RoleService roleService,
                               OrgRepository orgRepository, CreatorOrgResolver creatorOrgResolver) {
        this.authClient = authClient;
        this.roleService = roleService;
        this.orgRepository = orgRepository;
        this.creatorOrgResolver = creatorOrgResolver;
    }

    /** 平台超管返回 null；机构管理员返回所属机构编码。 */
    private String orgScope(HttpServletRequest http) {
        if (Boolean.TRUE.equals(http.getAttribute("superAdmin"))) {
            return null;
        }
        return (String) http.getAttribute("org");
    }

    private void ensureScope(UserSummary user, String scope) {
        if (scope != null && (user.getOrgCode() == null || !user.getOrgCode().startsWith(scope))) {
            throw AppException.forbidden("用户超出当前机构管理范围");
        }
    }

    /** 新增用户必须且只能选择一个角色。 */
    private void ensureSingleRole(List<String> roles) {
        if (roles == null || roles.size() != 1
                || roles.get(0) == null || roles.get(0).trim().isEmpty()) {
            throw AppException.badRequest("exactly one role is required");
        }
    }

    private void requireSuperAdmin(HttpServletRequest http) {
        if (!Boolean.TRUE.equals(http.getAttribute("superAdmin"))) {
            throw AppException.forbidden("仅平台超级管理员可分配用户机构与角色");
        }
    }

    /** 平台超管创建且当前仍持有该机构管理员角色的账号不可删除。 */
    private void ensureDeletable(UserSummary target) {
        if (!"SUPER_ADMIN".equalsIgnoreCase(target.getCreateSource()) || target.getRoles() == null) {
            return;
        }
        String orgAdminRole = target.getOrgCode() == null ? null : "ORG_ADMIN_" + target.getOrgCode();
        for (String role : target.getRoles()) {
            if ("ORG_ADMIN".equalsIgnoreCase(role)
                    || (orgAdminRole != null && orgAdminRole.equalsIgnoreCase(role))) {
                throw AppException.forbidden("平台超级管理员创建的机构管理员不可删除");
            }
        }
    }

    /**
     * 机构管理员不能授予 SUPER_ADMIN 或平台级角色，也不能授予本机构范围之外的角色。
     */
    private void ensureRolesAllowed(List<String> roles, String scope) {
        if (scope == null || roles == null) {
            return;
        }
        Map<String, Role> roleByCode = new HashMap<String, Role>();
        for (Role role : roleService.findByCodes(roles)) {
            roleByCode.put(role.getCode(), role);
        }
        for (String role : roles) {
            if ("SUPER_ADMIN".equalsIgnoreCase(role)) {
                throw AppException.forbidden("机构管理员不能授予平台超级管理员角色");
            }
            Role resolved = roleByCode.get(role);
            if (resolved == null || resolved.getOrgCode() == null
                    || !resolved.getOrgCode().startsWith(scope)) {
                throw AppException.forbidden("机构管理员不能授予本机构范围之外的角色: " + role);
            }
        }
    }

    /**
     * 新增用户只能选择「本机构」的角色：角色归属机构必须落在创建者本机构范围内；
     * 平台级角色（org_code 为空，如内置 SUPER_ADMIN）仅平台超管可选。
     * 未知角色编码直接拒绝，避免把脏数据写进用户账号。
     */
    private void ensureCreatableRoles(List<Role> roles, String creatorOrg, boolean superAdmin) {
        for (Role role : roles) {
            String roleOrg = role.getOrgCode() == null ? null : role.getOrgCode().trim();
            if (roleOrg == null || roleOrg.isEmpty()) {
                if (!superAdmin) {
                    throw AppException.forbidden("机构管理员不能授予平台级角色: " + role.getCode());
                }
                continue;
            }
            if (creatorOrg == null || !roleOrg.startsWith(creatorOrg)) {
                throw AppException.forbidden("只能选择本机构的角色: " + role.getCode());
            }
        }
    }

    /** 按编码解析角色；任一编码不存在即拒绝。 */
    private List<Role> resolveRoles(List<String> codes) {
        Map<String, Role> roleByCode = new HashMap<String, Role>();
        for (Role role : roleService.findByCodes(codes)) {
            roleByCode.put(role.getCode(), role);
        }
        List<Role> resolved = new ArrayList<Role>();
        for (String code : codes) {
            Role role = roleByCode.get(code);
            if (role == null) {
                throw AppException.badRequest("角色不存在: " + code);
            }
            resolved.add(role);
        }
        return resolved;
    }

    @GetMapping
    public ApiResponse<List<UserSummary>> list(HttpServletRequest http) {
        String scope = orgScope(http);
        List<UserSummary> users = authClient.listUsers();
        if (scope != null) {
            users.removeIf((user) -> user.getOrgCode() == null || !user.getOrgCode().startsWith(scope));
        }
        return ApiResponse.success(users);
    }

    /** 创建用户（凭证 + 初始角色）；账号归属创建者本机构。 */
    @PostMapping
    public ApiResponse<UserSummary> create(@RequestBody CreateUserRequest request, HttpServletRequest http) {
        if (request.getPassword() == null || request.getPassword().length() < 8) {
            throw AppException.badRequest("password must be at least 8 characters");
        }
        boolean superAdmin = Boolean.TRUE.equals(http.getAttribute("superAdmin"));
        List<String> roles = request.getRoles() == null ? new ArrayList<String>() : request.getRoles();
        ensureSingleRole(roles);
        // 角色必须是创建者本机构的角色（平台级角色仅超管可选），且编码必须真实存在
        List<Role> resolvedRoles = resolveRoles(roles);
        String creatorOrg = creatorOrgResolver.resolve(http);
        ensureCreatableRoles(resolvedRoles, creatorOrg, superAdmin);
        Object subject = http.getAttribute("subject");
        String createBy = subject == null ? "unknown" : subject.toString();
        String createSource = superAdmin ? "SUPER_ADMIN" : "ORG_ADMIN";
        UserSummary user = authClient.createUserWithSource(
                request.getUsername(), request.getPassword(), roles, createBy, createSource);
        Org org = orgRepository.findByCode(creatorOrg)
                .orElseThrow(() -> AppException.badRequest("org not found: " + creatorOrg));
        user = authClient.syncIdentity(user.getId(), org.getId(), org.getCode());
        AdminAuditLogger.success(http, "user.create",
                user == null ? request.getUsername() : user.getId(),
                "username=" + request.getUsername() + ", roles=" + roles
                        + ", org=" + creatorOrg);
        return ApiResponse.success(user);
    }

    /** 更新用户名/启停。 */
    @PutMapping("/{id}")
    public ApiResponse<UserSummary> update(@PathVariable String id,
                                           @RequestBody UpdateUserRequest request,
                                           HttpServletRequest http) {
        ensureScope(findUser(id), orgScope(http));
        UserSummary updated = authClient.updateUser(id, request.getUsername(),
                null, request.getStatus());
        AdminAuditLogger.success(http, "user.update", id,
                "username=" + request.getUsername() + ", status=" + request.getStatus());
        return ApiResponse.success(updated);
    }

    /** 重置密码（tokenVersion 递增，全端强制下线）。 */
    @PostMapping("/{id}/password")
    public ApiResponse<UserSummary> resetPassword(@PathVariable String id,
                                                  @RequestBody Map<String, String> body,
                                                  HttpServletRequest http) {
        String password = body.get("password");
        if (password == null || password.length() < 8) {
            throw AppException.badRequest("password must be at least 8 characters");
        }
        ensureScope(findUser(id), orgScope(http));
        UserSummary updated = authClient.resetPassword(id, password);
        AdminAuditLogger.success(http, "user.resetPassword", id, "password reset");
        return ApiResponse.success(updated);
    }

    /**
     * 分配机构与/或角色并同步到 auth-service。
     * roles 与 orgId 至少提供一个。
     */
    @PostMapping("/{id}/assign")
    @RequireRoles({"SUPER_ADMIN"})
    public ApiResponse<UserSummary> assign(@PathVariable String id,
                                           @RequestBody AssignRequest request,
                                           HttpServletRequest http) {
        requireSuperAdmin(http);
        if (request.getRoles() == null && request.getOrgId() == null) {
            throw AppException.badRequest("roles or orgId required");
        }
        String scope = orgScope(http);
        UserSummary current = findUser(id);
        ensureScope(current, scope);
        List<String> roles = request.getRoles() != null
                ? request.getRoles() : current.getRoles();
        ensureRolesAllowed(roles, scope);
        String orgId = request.getOrgId() != null ? request.getOrgId() : current.getOrgId();
        String orgCode = current.getOrgCode();
        if (request.getOrgId() != null) {
            Org org = orgRepository.findById(request.getOrgId())
                    .orElseThrow(() -> AppException.badRequest("org not found: " + request.getOrgId()));
            if (scope != null && !org.getCode().startsWith(scope)) {
                throw AppException.forbidden("不能将用户分配到当前机构之外");
            }
            orgCode = org.getCode();
        }
        // 先更新角色，再同步机构信息
        authClient.updateUser(id, null, roles, null);
        UserSummary updated = authClient.syncIdentity(id, orgId, orgCode);
        AdminAuditLogger.success(http, "user.assign", id, "roles=" + roles + ", orgId=" + orgId);
        return ApiResponse.success(updated);
    }

    /** 物理删除用户：机构管理员仅限本机构及下级，平台超管创建的机构管理员受保护。 */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String id, HttpServletRequest http) {
        String scope = orgScope(http);
        UserSummary target = findUser(id);
        ensureScope(target, scope);
        Object subject = http.getAttribute("subject");
        if (subject != null && id.equals(subject.toString())) {
            throw AppException.forbidden("不能删除当前登录用户");
        }
        ensureDeletable(target);
        authClient.deleteUser(id);
        AdminAuditLogger.success(http, "user.delete", id,
                "username=" + target.getUsername() + ", source=" + target.getCreateSource());
        return ApiResponse.success(null);
    }

    private UserSummary findUser(String id) {
        for (UserSummary user : authClient.listUsers()) {
            if (id.equals(user.getId())) {
                return user;
            }
        }
        throw AppException.notFound("user not found: " + id);
    }

    public static class CreateUserRequest {
        private String username;
        private String password;
        private List<String> roles;
        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }
        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
        public List<String> getRoles() { return roles; }
        public void setRoles(List<String> roles) { this.roles = roles; }
    }

    public static class UpdateUserRequest {
        private String username;
        private String status;
        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
    }

    public static class AssignRequest {
        private List<String> roles;
        private String orgId;
        public List<String> getRoles() { return roles; }
        public void setRoles(List<String> roles) { this.roles = roles; }
        public String getOrgId() { return orgId; }
        public void setOrgId(String orgId) { this.orgId = orgId; }
    }
}
