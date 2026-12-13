package com.iot.admin.role;

import com.iot.admin.audit.AdminAuditLogger;
import com.iot.admin.common.ApiResponse;
import com.iot.admin.common.AppException;
import com.iot.admin.menu.NonGrantableMenus;
import com.iot.admin.menu.SuperAdminOnlyMenus;
import com.iot.admin.org.CreatorOrgResolver;
import com.iot.admin.org.Org;
import com.iot.admin.org.OrgRepository;
import com.iot.admin.product.ProductService;
import com.iot.admin.security.RequireRoles;
import org.springframework.beans.factory.annotation.Autowired;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.constraints.NotBlank;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 角色管理：角色归属机构（sys_role.org_code，NULL = 平台级）。
 * 平台超管全局管理；机构管理员只能查看本机构（含下级）的角色并新增角色，
 * 且只能在本机构产品范围内勾选菜单；编辑/删除角色仅平台超管可操作。
 */
@RestController
@RequestMapping("/api/admin/roles")
@RequireRoles({"SUPER_ADMIN", "ORG_ADMIN"})
public class RoleController {

    private final RoleService roleService;
    private final ProductService productService;
    private final SuperAdminOnlyMenus superAdminOnlyMenus;
    private final NonGrantableMenus nonGrantableMenus;
    private final OrgRepository orgRepository;
    private final CreatorOrgResolver creatorOrgResolver;

    @Autowired
    public RoleController(RoleService roleService, ProductService productService,
                          SuperAdminOnlyMenus superAdminOnlyMenus,
                          NonGrantableMenus nonGrantableMenus,
                          OrgRepository orgRepository,
                          CreatorOrgResolver creatorOrgResolver) {
        this.roleService = roleService;
        this.productService = productService;
        this.superAdminOnlyMenus = superAdminOnlyMenus;
        this.nonGrantableMenus = nonGrantableMenus;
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

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list(HttpServletRequest http) {
        String scope = orgScope(http);
        List<Map<String, Object>> result = roleService.listAll().stream()
                .filter((role) -> scope == null
                        || (role.getOrgCode() != null && role.getOrgCode().startsWith(scope)))
                .map(this::toView)
                .collect(Collectors.toList());
        return ApiResponse.success(result);
    }

    /**
     * 新增用户时可选择的角色：只能选本机构（及下级机构）的角色；
     * 平台级角色（org_code 为空，如内置 SUPER_ADMIN）仅平台超管可见。
     * 与 {@link com.iot.admin.user.AdminUserController} 的创建校验保持同一套规则。
     */
    @GetMapping("/creatable")
    public ApiResponse<List<Map<String, Object>>> creatable(HttpServletRequest http) {
        String creatorOrg = creatorOrgResolver.resolve(http);
        boolean superAdmin = Boolean.TRUE.equals(http.getAttribute("superAdmin"));
        List<Map<String, Object>> result = roleService.listAll().stream()
                .filter((role) -> isCreatable(role, creatorOrg, superAdmin))
                .map(this::toView)
                .collect(Collectors.toList());
        return ApiResponse.success(result);
    }

    /** 角色是否可用于「新增用户」：平台级角色仅超管；其余须落在创建者本机构范围内。 */
    private boolean isCreatable(Role role, String creatorOrg, boolean superAdmin) {
        String orgCode = role.getOrgCode() == null ? "" : role.getOrgCode().trim();
        if (orgCode.isEmpty()) {
            return superAdmin;
        }
        return creatorOrg != null && orgCode.startsWith(creatorOrg);
    }

    @PostMapping
    public ApiResponse<Role> create(@RequestBody SaveRoleRequest request, HttpServletRequest http) {
        if (request.getCode() == null || request.getCode().trim().isEmpty()) {
            throw AppException.badRequest("role code is required");
        }
        String scope = orgScope(http);
        enforceProductCap(request, scope);
        // 新建角色一律归属创建者本机构：超管=总部，机构管理员=自己机构；所属机构不得为空
        String creatorOrg = creatorOrgResolver.resolve(http);
        String requested = request.getOrgCode() == null ? null : request.getOrgCode().trim();
        if (requested != null && !requested.isEmpty() && !requested.equals(creatorOrg)) {
            throw AppException.forbidden("角色只能创建在创建者所在机构: " + requested);
        }
        orgRepository.findByCode(creatorOrg)
                .orElseThrow(() -> AppException.badRequest("org not found: " + creatorOrg));
        Role role = roleService.create(request.getCode(), request.getName(),
                request.getMenuIds(), creatorOrg);
        AdminAuditLogger.success(http, "role.create", role.getId(),
                "code=" + request.getCode() + ", orgCode=" + creatorOrg);
        return ApiResponse.success(role);
    }

    @PutMapping("/{id}")
    public ApiResponse<Role> update(@PathVariable String id, @RequestBody SaveRoleRequest request,
                                    HttpServletRequest http) {
        requireSuperAdmin(http);
        String scope = orgScope(http);
        ensureInScope(id, scope);
        enforceProductCap(request, scope);
        Role role = roleService.update(id, request.getName(), request.getMenuIds(), request.getStatus());
        AdminAuditLogger.success(http, "role.update", id,
                "name=" + request.getName() + ", status=" + request.getStatus());
        return ApiResponse.success(role);
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String id, HttpServletRequest http) {
        requireSuperAdmin(http);
        ensureInScope(id, orgScope(http));
        roleService.delete(id);
        AdminAuditLogger.success(http, "role.delete", id, "");
        return ApiResponse.success(null);
    }

    /** 编辑/删除角色仅平台超管可操作：机构管理员只查看与新增。 */
    private void requireSuperAdmin(HttpServletRequest http) {
        if (!Boolean.TRUE.equals(http.getAttribute("superAdmin"))) {
            throw AppException.forbidden("机构管理员不能编辑或删除角色");
        }
    }

    /** 机构管理员只能操作本机构（含下级）的角色；平台级角色（org_code 为空）仅超管可操作。 */
    private void ensureInScope(String id, String scope) {
        if (scope == null) {
            return;
        }
        Role role = roleService.findById(id)
                .orElseThrow(() -> AppException.notFound("role not found: " + id));
        if (role.getOrgCode() == null || !role.getOrgCode().startsWith(scope)) {
            throw AppException.forbidden("角色超出当前机构管理范围");
        }
    }

    /**
     * 机构管理员只能勾选机构产品范围内的菜单。
     * 仅平台超管可见的菜单（菜单管理/产品列表/参数列表/用户访问管理）静默剔除：
     * 它们本就不该出现在机构角色上，存量角色仍残留这些 id 时不该直接判越权。
     * 不可授权的僵尸按钮（见 {@link NonGrantableMenus}）同样静默剔除——
     * 它们不解锁任何功能，勾了只会让授权树失真。
     */
    private void enforceProductCap(SaveRoleRequest request, String scope) {
        if (scope == null) {
            return;
        }
        if (request.getMenuIds() == null) {
            return;
        }
        Set<String> blocked = new java.util.LinkedHashSet<>(superAdminOnlyMenus.restrictedMenuIds());
        blocked.addAll(nonGrantableMenus.restrictedMenuIds());
        List<String> requested = request.getMenuIds().stream()
                .filter(id -> !blocked.contains(id)).collect(Collectors.toList());
        request.setMenuIds(requested);
        Set<String> cap = productService.allowedMenuIdsForOrg(scope);
        List<String> illegal = requested.stream()
                .filter(id -> !cap.contains(id)).collect(Collectors.toList());
        if (!illegal.isEmpty()) {
            throw AppException.forbidden("菜单超出机构产品范围: " + illegal);
        }
    }

    private Map<String, Object> toView(Role role) {
        Map<String, Object> view = new java.util.LinkedHashMap<String, Object>();
        view.put("id", role.getId());
        view.put("code", role.getCode());
        view.put("orgCode", role.getOrgCode());
        // 机构名：用于列表展示「所属机构」；查不到时回退显示编码，平台级角色保持空
        view.put("orgName", orgNameOf(role.getOrgCode()));
        view.put("name", role.getName());
        view.put("menuIds", role.getMenuIds());
        view.put("builtIn", role.isBuiltIn());
        view.put("status", role.getStatus());
        return view;
    }

    /** 机构编码 → 名称；未匹配时回退显示编码本身，无编码（平台级角色）返回空串。 */
    private String orgNameOf(String orgCode) {
        if (orgCode == null || orgCode.isEmpty()) {
            return "";
        }
        return orgRepository.findByCode(orgCode).map(Org::getName).orElse(orgCode);
    }

    public static class SaveRoleRequest {
        /** 创建必填；更新时忽略（角色编码不可变） */
        private String code;
        /** 归属机构编码（仅平台超管创建时可指定；缺省为平台级角色） */
        private String orgCode;
        private String name;
        private List<String> menuIds;
        private String status;
        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
        public String getOrgCode() { return orgCode; }
        public void setOrgCode(String orgCode) { this.orgCode = orgCode; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public List<String> getMenuIds() { return menuIds; }
        public void setMenuIds(List<String> menuIds) { this.menuIds = menuIds; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
    }
}
