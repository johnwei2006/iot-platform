package com.iot.admin.org;

import com.iot.admin.audit.AdminAuditLogger;
import com.iot.admin.common.ApiResponse;
import com.iot.admin.common.AppException;
import com.iot.admin.internal.AuthInternalClient;
import com.iot.admin.parameter.ParameterService;
import com.iot.admin.product.ProductService;
import com.iot.admin.role.Role;
import com.iot.admin.role.RoleService;
import com.iot.admin.security.RequireRoles;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.NotBlank;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 机构管理：平台超管维护全部机构；机构管理员管理所属机构及其下级，并可新增下级机构。 */
@RestController
@RequestMapping("/api/admin/orgs")
@RequireRoles({"SUPER_ADMIN", "ORG_ADMIN"})
public class OrgController {

    private final OrgService orgService;
    private final OrgRepository orgRepository;
    private final AuthInternalClient authClient;
    private final ProductService productService;
    private final RoleService roleService;
    private final OrgCodeAllocator orgCodeAllocator;
    private final ParameterService parameterService;

    @Autowired
    public OrgController(OrgService orgService, OrgRepository orgRepository, AuthInternalClient authClient,
                         ProductService productService, RoleService roleService, OrgCodeAllocator orgCodeAllocator,
                         ParameterService parameterService) {
        this.orgService = orgService;
        this.orgRepository = orgRepository;
        this.authClient = authClient;
        this.productService = productService;
        this.roleService = roleService;
        this.orgCodeAllocator = orgCodeAllocator;
        this.parameterService = parameterService;
    }

    /** 平台超管返回 null（全部机构）；机构管理员返回所属机构编码。 */
    private String orgScope(HttpServletRequest http) {
        if (Boolean.TRUE.equals(http.getAttribute("superAdmin"))) {
            return null;
        }
        Object raw = http.getAttribute("org");
        String scope = raw == null ? null : raw.toString().trim();
        if (scope == null || scope.isEmpty()) {
            throw AppException.forbidden("机构信息缺失");
        }
        return scope;
    }

    private boolean inScope(String code, String scope) {
        return code != null && scope != null && code.startsWith(scope);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> filterTree(List<Map<String, Object>> nodes, String scope) {
        List<Map<String, Object>> result = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> node : nodes) {
            String code = (String) node.get("code");
            List<Map<String, Object>> children = filterTree(
                    (List<Map<String, Object>>) node.get("children"), scope);
            if (inScope(code, scope) || !children.isEmpty()) {
                Map<String, Object> copy = new HashMap<String, Object>(node);
                copy.put("children", children);
                result.add(copy);
            }
        }
        return result;
    }

    @GetMapping
    public ApiResponse<List<Org>> list(HttpServletRequest http) {
        String scope = orgScope(http);
        List<Org> orgs = orgService.listAll();
        if (scope != null) {
            orgs.removeIf((org) -> !inScope(org.getCode(), scope));
        }
        return ApiResponse.success(orgs);
    }

    @GetMapping("/tree")
    public ApiResponse<List<Map<String, Object>>> tree(HttpServletRequest http) {
        String scope = orgScope(http);
        List<Map<String, Object>> nodes = orgService.tree();
        return ApiResponse.success(scope == null ? nodes : filterTree(nodes, scope));
    }

    /**
     * 推荐下一个可用机构编码：parent 为空 = 一级机构（仅超管）；否则分配该父机构下的子编码。
     * 机构管理员只能取本机构 scope 内的父编码，避免前端手填越权/层级错误。
     */
    @GetMapping("/next-code")
    public ApiResponse<Map<String, String>> nextCode(
            @RequestParam(value = "parent", required = false) String parent,
            HttpServletRequest http) {
        String scope = orgScope(http);
        String code;
        if (parent == null || parent.trim().isEmpty()) {
            if (scope != null) {
                throw AppException.forbidden("机构管理员只能创建下级机构");
            }
            code = orgCodeAllocator.allocate();
        } else {
            OrgCode.validate(parent.trim());
            if (scope != null && !inScope(parent.trim(), scope)) {
                throw AppException.forbidden("机构超出当前账号管理范围");
            }
            code = orgCodeAllocator.allocateChild(parent.trim());
        }
        Map<String, String> result = new HashMap<String, String>();
        result.put("code", code);
        return ApiResponse.success(result);
    }

    @PostMapping
    public ApiResponse<Org> create(@RequestBody CreateOrgRequest request, HttpServletRequest http) {
        String scope = orgScope(http);
        if (scope != null) {
            String parentCode = orgService.parentCodeOf(request.getCode());
            if (parentCode == null || !inScope(parentCode, scope)) {
                throw AppException.forbidden("机构超出当前账号管理范围");
            }
        }
        Org org = orgService.create(request.getCode(), request.getName(),
                request.getLeader(), request.getPhone(), request.getSort(),
                request.getLongitude(), request.getLatitude());
        AdminAuditLogger.success(http, "org.create", org.getId(), "code=" + request.getCode());
        return ApiResponse.success(org);
    }

    /**
     * 一级机构创建全流程：建机构 → 分配产品（必选）→ 自动创建机构专属管理员角色
     * （code = ORG_ADMIN_<机构编码>、org_code = 机构编码，菜单权限 = 机构产品菜单并集）
     * → 创建管理员账号并绑定该角色与机构。
     * 校验全部前置，任一失败不落任何数据；auth-service 为跨服务调用、无分布式事务，
     * 依赖角色按编码 upsert 幂等与机构编码唯一约束，失败可直接重试。
     */
    @PostMapping("/create-with-admin")
    @RequireRoles({"SUPER_ADMIN"})
    public ApiResponse<Org> createWithAdmin(@RequestBody CreateOrgWithAdminRequest request,
                                            HttpServletRequest http) {
        String adminUsername = request.getAdminUsername() == null ? "" : request.getAdminUsername().trim();
        boolean invalid = request.getCode() == null || request.getCode().trim().isEmpty()
                || request.getName() == null || request.getName().trim().isEmpty()
                || adminUsername.isEmpty()
                || request.getAdminPassword() == null || request.getAdminPassword().length() < 8
                || request.getProductIds() == null || request.getProductIds().isEmpty();
        if (invalid) {
            throw AppException.badRequest(
                    "org code/name, at least one product, admin username and a password of at least 8 characters are required");
        }
        Org org = orgService.create(request.getCode(), request.getName(), request.getLeader(),
                request.getPhone(), request.getSort(), request.getLongitude(), request.getLatitude());
        productService.assignOrgProducts(org.getId(), request.getProductIds());
        Role role = roleService.syncOrgAdminRole(org.getCode(), org.getName(),
                productService.allowedMenuIdsForOrg(org.getCode()));
        Object subject = http.getAttribute("subject");
        AuthInternalClient.UserSummary admin = authClient.createUserWithSource(
                adminUsername, request.getAdminPassword(), List.of(role.getCode()),
                subject == null ? "unknown" : subject.toString(), "SUPER_ADMIN");
        authClient.syncIdentity(admin.getId(), org.getId(), org.getCode());
        AdminAuditLogger.success(http, "org.createWithAdmin", org.getId(),
                "code=" + request.getCode() + ", adminUsername=" + adminUsername
                        + ", products=" + request.getProductIds().size() + ", role=" + role.getCode());
        return ApiResponse.success(org);
    }

    @PutMapping("/{id}")
    public ApiResponse<Org> update(@PathVariable String id, @RequestBody UpdateOrgRequest request,
                                   HttpServletRequest http) {
        String scope = orgScope(http);
        Org target = orgRepository.findById(id)
                .orElseThrow(() -> AppException.notFound("org not found: " + id));
        if (scope != null && !inScope(target.getCode(), scope)) {
            throw AppException.forbidden("机构超出当前账号管理范围");
        }
        Org updated = orgService.update(id, request.getName(),
                request.getLeader(), request.getPhone(), request.getSort(), request.getStatus(),
                request.getLongitude(), request.getLatitude());
        AdminAuditLogger.success(http, "org.update", id, "code=" + updated.getCode());
        return ApiResponse.success(updated);
    }

    /**
     * 删除机构：平台超管可删除任意机构；机构管理员仅可删除本机构的下级机构
     * （不能删除本级机构，也不能操作其它机构）。
     * 机构关联数据（产品分配行、机构参数副本）随机构一并清理，避免孤儿行。
     */
    @DeleteMapping("/{id}")
    @RequireRoles({"SUPER_ADMIN", "ORG_ADMIN"})
    public ApiResponse<Void> delete(@PathVariable String id, HttpServletRequest http) {
        String scope = orgScope(http);
        Org org = orgRepository.findById(id)
                .orElseThrow(() -> AppException.notFound("org not found: " + id));
        if (scope != null) {
            if (scope.equals(org.getCode())) {
                throw AppException.forbidden("不能删除本机构");
            }
            if (!inScope(org.getCode(), scope)) {
                throw AppException.forbidden("机构超出当前账号管理范围");
            }
        }
        orgService.delete(id, authClient::hasUsersUnderOrg);
        // 机构删除后清理其专属管理员角色（org_code 归属该机构），避免孤儿角色
        roleService.findOrgAdminRole(org.getCode())
                .ifPresent(role -> roleService.delete(role.getId()));
        // 清理机构关联数据：产品分配行与机构参数副本（sys_parameter_org / sys_product_org 无外键约束）
        productService.clearOrgProducts(org.getId());
        parameterService.clearOrgParameters(org.getId());
        AdminAuditLogger.success(http, "org.delete", id, "code=" + org.getCode());
        return ApiResponse.success(null);
    }

    public static class CreateOrgRequest {
        @NotBlank
        private String code;
        @NotBlank
        private String name;
        private String leader;
        private String phone;
        /** 机构所在位置经度（地图选点结果，可空） */
        private String longitude;
        /** 机构所在位置纬度（地图选点结果，可空） */
        private String latitude;
        private String sort;
        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getLeader() { return leader; }
        public void setLeader(String leader) { this.leader = leader; }
        public String getPhone() { return phone; }
        public void setPhone(String phone) { this.phone = phone; }
        public String getLongitude() { return longitude; }
        public void setLongitude(String longitude) { this.longitude = longitude; }
        public String getLatitude() { return latitude; }
        public void setLatitude(String latitude) { this.latitude = latitude; }
        public String getSort() { return sort; }
        public void setSort(String sort) { this.sort = sort; }
    }

    public static class CreateOrgWithAdminRequest extends CreateOrgRequest {
        /** 分配给本机构的产品（必选，至少一个）；创建时同时生成机构专属管理员角色。 */
        private List<String> productIds;
        private String adminUsername;
        private String adminPassword;
        public List<String> getProductIds() { return productIds; }
        public void setProductIds(List<String> productIds) { this.productIds = productIds; }
        public String getAdminUsername() { return adminUsername; }
        public void setAdminUsername(String adminUsername) { this.adminUsername = adminUsername; }
        public String getAdminPassword() { return adminPassword; }
        public void setAdminPassword(String adminPassword) { this.adminPassword = adminPassword; }
    }

    public static class UpdateOrgRequest {
        private String name;
        private String leader;
        private String phone;
        /** 机构所在位置经度；null 表示不修改，空串表示清空 */
        private String longitude;
        /** 机构所在位置纬度；null 表示不修改，空串表示清空 */
        private String latitude;
        private String sort;
        private String status;
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getLeader() { return leader; }
        public void setLeader(String leader) { this.leader = leader; }
        public String getPhone() { return phone; }
        public void setPhone(String phone) { this.phone = phone; }
        public String getLongitude() { return longitude; }
        public void setLongitude(String longitude) { this.longitude = longitude; }
        public String getLatitude() { return latitude; }
        public void setLatitude(String latitude) { this.latitude = latitude; }
        public String getSort() { return sort; }
        public void setSort(String sort) { this.sort = sort; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
    }
}
