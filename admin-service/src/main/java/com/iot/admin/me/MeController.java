package com.iot.admin.me;

import com.iot.admin.common.ApiResponse;
import com.iot.admin.menu.Menu;
import com.iot.admin.menu.MenuService;
import com.iot.admin.parameter.ParameterService;
import com.iot.admin.product.ProductPermissionResolver;
import com.iot.admin.org.Org;
import com.iot.admin.org.OrgRepository;
import com.iot.admin.role.Role;
import com.iot.admin.role.RoleService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 当前管理员上下文（动态菜单/按钮权限）：
 * JwtAuthFilter 已验签并写入身份属性；SUPER_ADMIN 拥有全部菜单与权限点。
 */
@RestController
@RequestMapping("/api/admin")
public class MeController {

    private static final Logger log = LoggerFactory.getLogger(MeController.class);
    private static final List<String> BRAND_PARAM_CODES = List.of("010006", "010007", "020001");

    private final MenuService menuService;
    private final RoleService roleService;
    private final OrgRepository orgRepository;
    private final ProductPermissionResolver permissionResolver;
    private final ParameterService parameterService;

    @Autowired
    public MeController(MenuService menuService, RoleService roleService,
                        OrgRepository orgRepository, ProductPermissionResolver permissionResolver,
                        ParameterService parameterService) {
        this.menuService = menuService;
        this.roleService = roleService;
        this.orgRepository = orgRepository;
        this.permissionResolver = permissionResolver;
        this.parameterService = parameterService;
    }

    @GetMapping("/me")
    public ApiResponse<Map<String, Object>> me(HttpServletRequest request) {
        String subject = (String) request.getAttribute("subject");
        @SuppressWarnings("unchecked")
        List<String> roles = (List<String>) request.getAttribute("roles");
        String orgCode = (String) request.getAttribute("org");
        boolean superAdmin = Boolean.TRUE.equals(request.getAttribute("superAdmin"));

        List<String> roleMenuIds = new ArrayList<String>();
        if (!superAdmin) {
            List<Role> userRoles = roleService.findByCodes(roles == null
                    ? new ArrayList<String>() : roles);
            for (Role role : userRoles) {
                roleMenuIds.addAll(role.getMenuIds());
            }
        }
        ProductPermissionResolver.Resolved resolved = permissionResolver.resolve(orgCode, superAdmin, roleMenuIds);
        List<String> menuIds = menuIdsOf(resolved.getMenus());

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("user", userInfo(subject, roles, orgCode, orgOf(orgCode), superAdmin));
        result.put("menus", superAdmin ? menuService.tree() : menuService.treeOf(menuIds));
        result.put("perms", resolved.getPerms());
        result.put("products", resolved.getProducts());
        result.put("parameters", resolveParameters(orgCode));
        return ApiResponse.success(result);
    }

    private List<String> menuIdsOf(List<Menu> menus) {
        List<String> ids = new ArrayList<String>();
        for (Menu menu : menus) {
            ids.add(menu.getId());
        }
        return ids;
    }

    /** 品牌参数只是增强信息，查询失败不能拖垮 /me 的菜单与权限。 */
    private Map<String, String> resolveParameters(String orgCode) {
        try {
            return parameterService.resolveEffective(orgCode, BRAND_PARAM_CODES);
        } catch (RuntimeException e) {
            log.warn("Resolve brand parameters failed for org {}: {}", orgCode, e.getMessage());
            return new LinkedHashMap<String, String>();
        }
    }

    /**
     * 当前账号所属机构；机构不存在时返回 null。
     * 名称与经纬度一次查出即可，避免为坐标再查一次库。
     */
    private Org orgOf(String orgCode) {
        if (orgCode == null || orgCode.isEmpty()) {
            return null;
        }
        return orgRepository.findByCode(orgCode).orElse(null);
    }

    private Map<String, Object> userInfo(String subject, List<String> roles,
                                         String orgCode, Org org, boolean superAdmin) {
        Map<String, Object> user = new LinkedHashMap<String, Object>();
        user.put("id", subject);
        user.put("username", subject);
        user.put("roles", roles == null ? new ArrayList<String>() : roles);
        user.put("orgCode", orgCode);
        // 未匹配到机构时回退显示编码本身
        user.put("orgName", org != null ? org.getName() : (orgCode == null ? "" : orgCode));
        // 机构位置：前端地图默认定位到所属机构；未设置位置时为 null
        user.put("orgLongitude", org == null ? null : org.getLongitude());
        user.put("orgLatitude", org == null ? null : org.getLatitude());
        user.put("superAdmin", superAdmin);
        return user;
    }
}
