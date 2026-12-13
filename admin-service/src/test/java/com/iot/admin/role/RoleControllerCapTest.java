package com.iot.admin.role;

import com.iot.admin.common.AppException;
import com.iot.admin.config.AdminProperties;
import com.iot.admin.menu.NonGrantableMenus;
import com.iot.admin.menu.SuperAdminOnlyMenus;
import com.iot.admin.org.CreatorOrgResolver;
import com.iot.admin.org.Org;
import com.iot.admin.org.OrgRepository;
import com.iot.admin.product.ProductService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RoleControllerCapTest {

    @Mock
    private RoleService roleService;
    @Mock
    private ProductService productService;
    @Mock
    private SuperAdminOnlyMenus superAdminOnlyMenus;
    @Mock
    private NonGrantableMenus nonGrantableMenus;
    @Mock
    private OrgRepository orgRepository;

    private RoleController controller;

    @BeforeEach
    void setUp() {
        controller = new RoleController(roleService, productService, superAdminOnlyMenus,
                nonGrantableMenus, orgRepository, new CreatorOrgResolver(new AdminProperties()));
    }

    private HttpServletRequest orgRequest() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(false);
        // 部分用例在到达 orgScope 之前就被拒绝，这里放宽以免触发未使用桩告警
        lenient().when(request.getAttribute("org")).thenReturn("000002");
        return request;
    }

    private HttpServletRequest superRequest() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(true);
        // 超管令牌带总部机构（000001）；放宽以免触发未使用桩告警
        lenient().when(request.getAttribute("org")).thenReturn("000001");
        return request;
    }

    private Org org(String code) {
        Org o = new Org();
        o.setId("o-" + code);
        o.setCode(code);
        o.setName("机构" + code);
        return o;
    }

    private Role role(String code, String orgCode) {
        Role r = new Role();
        r.setId("r-" + code);
        r.setCode(code);
        r.setName(code);
        r.setOrgCode(orgCode);
        return r;
    }

    @Test
    void orgAdminCannotGrantMenuOutsideAssignedProducts() {
        HttpServletRequest request = orgRequest();
        when(productService.allowedMenuIdsForOrg("000002")).thenReturn(Set.of("m-iot"));
        RoleController.SaveRoleRequest body = new RoleController.SaveRoleRequest();
        body.setCode("ORG_ROLE");
        body.setMenuIds(List.of("m-iot", "m-system"));

        assertThrows(AppException.class, () -> controller.create(body, request));
        verify(roleService, never()).create(anyString(), any(), anyList(), anyString());
    }

    @Test
    void orgAdminCreatedRoleBelongsToOwnOrg() {
        HttpServletRequest request = orgRequest();
        when(productService.allowedMenuIdsForOrg("000002")).thenReturn(Set.of("m-iot"));
        when(orgRepository.findByCode("000002")).thenReturn(Optional.of(org("000002")));
        RoleController.SaveRoleRequest body = new RoleController.SaveRoleRequest();
        body.setCode("ORG_ROLE");
        body.setMenuIds(List.of("m-iot"));
        when(roleService.create(anyString(), any(), any(), any())).thenReturn(new Role());

        controller.create(body, request);

        verify(roleService).create("ORG_ROLE", null, List.of("m-iot"), "000002");
    }

    @Test
    void orgAdminGrantOfSuperAdminOnlyMenuIsSilentlyDropped() {
        HttpServletRequest request = orgRequest();
        when(superAdminOnlyMenus.restrictedMenuIds()).thenReturn(Set.of("m-menu-mgmt"));
        when(productService.allowedMenuIdsForOrg("000002")).thenReturn(Set.of("m-iot"));
        when(orgRepository.findByCode("000002")).thenReturn(Optional.of(org("000002")));
        when(roleService.create(anyString(), any(), anyList(), anyString())).thenReturn(new Role());
        RoleController.SaveRoleRequest body = new RoleController.SaveRoleRequest();
        body.setCode("ORG_ROLE");
        body.setMenuIds(List.of("m-iot", "m-menu-mgmt"));

        controller.create(body, request);

        // 仅超管菜单被剔除，其余授权正常落库
        verify(roleService).create("ORG_ROLE", null, List.of("m-iot"), "000002");
    }

    @Test
    void superAdminMayDeleteRoleOfAnyOrg() {
        HttpServletRequest request = superRequest();

        controller.delete("r-x", request);

        verify(roleService).delete("r-x");
        // 超管无机构范围限制，不再做归属校验
        verify(roleService, never()).findById(anyString());
    }

    @Test
    void orgAdminCannotEditRole() {
        HttpServletRequest request = orgRequest();
        RoleController.SaveRoleRequest body = new RoleController.SaveRoleRequest();
        body.setName("改名");

        assertThrows(AppException.class, () -> controller.update("r-1", body, request));
        verify(roleService, never()).update(anyString(), any(), any(), any());
    }

    @Test
    void orgAdminCannotDeleteRole() {
        HttpServletRequest request = orgRequest();

        assertThrows(AppException.class, () -> controller.delete("r-1", request));
        verify(roleService, never()).delete(anyString());
    }

    @Test
    void superAdminMayEditRole() {
        HttpServletRequest request = superRequest();
        RoleController.SaveRoleRequest body = new RoleController.SaveRoleRequest();
        body.setName("改名");
        when(roleService.update(anyString(), any(), any(), any())).thenReturn(new Role());

        controller.update("r-1", body, request);

        verify(roleService).update("r-1", "改名", null, null);
    }

    @Test
    void orgAdminGrantOfNonGrantableZombieButtonIsSilentlyDropped() {
        HttpServletRequest request = orgRequest();
        when(superAdminOnlyMenus.restrictedMenuIds()).thenReturn(Set.of());
        when(nonGrantableMenus.restrictedMenuIds()).thenReturn(Set.of("m-node-create"));
        when(productService.allowedMenuIdsForOrg("000002")).thenReturn(Set.of("m-iot"));
        when(orgRepository.findByCode("000002")).thenReturn(Optional.of(org("000002")));
        when(roleService.create(anyString(), any(), anyList(), anyString())).thenReturn(new Role());
        RoleController.SaveRoleRequest body = new RoleController.SaveRoleRequest();
        body.setCode("ORG_ROLE");
        body.setMenuIds(List.of("m-iot", "m-node-create"));

        controller.create(body, request);

        // 僵尸按钮被剔除，其余授权正常落库
        verify(roleService).create("ORG_ROLE", null, List.of("m-iot"), "000002");
    }

    @Test
    void superAdminCreatedRoleIsLockedToRootOrg() {
        HttpServletRequest request = superRequest();
        when(orgRepository.findByCode("000001")).thenReturn(Optional.of(org("000001")));
        RoleController.SaveRoleRequest body = new RoleController.SaveRoleRequest();
        body.setCode("VIEWER");
        when(roleService.create(anyString(), any(), any(), any())).thenReturn(new Role());

        controller.create(body, request);

        // 超管创建的角色一律归属总部（000001），不再是平台级空机构
        verify(roleService).create("VIEWER", null, null, "000001");
    }

    @Test
    void roleCreateWithForeignOrgCodeIsRejected() {
        HttpServletRequest request = superRequest();
        RoleController.SaveRoleRequest body = new RoleController.SaveRoleRequest();
        body.setCode("VIEWER");
        body.setOrgCode("000002");

        AppException error = assertThrows(AppException.class, () -> controller.create(body, request));

        assertTrue(error.getMessage().contains("角色只能创建在创建者所在机构"));
        verify(roleService, never()).create(anyString(), any(), anyList(), anyString());
    }

    @Test
    void orgAdminCreatedRoleCannotDeclareOtherOrg() {
        HttpServletRequest request = orgRequest();
        when(productService.allowedMenuIdsForOrg("000002")).thenReturn(Set.of("m-iot"));
        RoleController.SaveRoleRequest body = new RoleController.SaveRoleRequest();
        body.setCode("ORG_ROLE");
        body.setMenuIds(List.of("m-iot"));
        body.setOrgCode("000003");

        AppException error = assertThrows(AppException.class, () -> controller.create(body, request));

        assertTrue(error.getMessage().contains("角色只能创建在创建者所在机构"));
        verify(roleService, never()).create(anyString(), any(), anyList(), anyString());
    }

    @Test
    void creatableRolesForSuperAdminContainRootOrgAndPlatformLevel() {
        HttpServletRequest request = superRequest();
        when(roleService.listAll()).thenReturn(List.of(
                role("HQ_ROLE", "000001"),
                role("ORG_ADMIN_000002", "000002"),
                role("SUPER_ADMIN", null)));

        List<Map<String, Object>> views = controller.creatable(request).getData();

        List<String> codes = views.stream().map(v -> String.valueOf(v.get("code"))).toList();
        assertEquals(List.of("HQ_ROLE", "SUPER_ADMIN"), codes);
    }

    @Test
    void creatableRolesForOrgAdminContainOwnOrgOnly() {
        HttpServletRequest request = orgRequest();
        when(roleService.listAll()).thenReturn(List.of(
                role("HQ_ROLE", "000001"),
                role("ORG_ADMIN_000002", "000002"),
                role("SUPER_ADMIN", null)));

        List<Map<String, Object>> views = controller.creatable(request).getData();

        List<String> codes = views.stream().map(v -> String.valueOf(v.get("code"))).toList();
        assertEquals(List.of("ORG_ADMIN_000002"), codes);
    }

    @Test
    void roleListExposesOrgCodeAndOrgName() {
        HttpServletRequest request = superRequest();
        Role role = new Role();
        role.setId("r-1");
        role.setCode("ORG_ADMIN_000002");
        role.setName("机构管理员");
        role.setOrgCode("000002");
        Org org = new Org();
        org.setCode("000002");
        org.setName("测试一级机构");
        when(roleService.listAll()).thenReturn(List.of(role));
        when(orgRepository.findByCode("000002")).thenReturn(Optional.of(org));

        List<Map<String, Object>> views = controller.list(request).getData();

        assertEquals(1, views.size());
        assertEquals("000002", views.get(0).get("orgCode"));
        assertEquals("测试一级机构", views.get(0).get("orgName"));
    }

    @Test
    void platformLevelRoleHasEmptyOrgName() {
        HttpServletRequest request = superRequest();
        Role role = new Role();
        role.setId("r-2");
        role.setCode("SUPER_ADMIN");
        role.setName("平台超级管理员");
        when(roleService.listAll()).thenReturn(List.of(role));

        List<Map<String, Object>> views = controller.list(request).getData();

        assertNull(views.get(0).get("orgCode"));
        assertEquals("", views.get(0).get("orgName"));
    }
}
