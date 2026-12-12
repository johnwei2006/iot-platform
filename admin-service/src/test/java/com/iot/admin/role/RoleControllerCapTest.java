package com.iot.admin.role;

import com.iot.admin.common.AppException;
import com.iot.admin.menu.SuperAdminOnlyMenus;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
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
    private OrgRepository orgRepository;

    private RoleController controller;

    @BeforeEach
    void setUp() {
        controller = new RoleController(roleService, productService, superAdminOnlyMenus, orgRepository);
    }

    private HttpServletRequest orgRequest() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(false);
        when(request.getAttribute("org")).thenReturn("000002");
        return request;
    }

    private HttpServletRequest superRequest() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(true);
        return request;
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
        when(roleService.create(anyString(), any(), anyList(), anyString())).thenReturn(new Role());
        RoleController.SaveRoleRequest body = new RoleController.SaveRoleRequest();
        body.setCode("ORG_ROLE");
        body.setMenuIds(List.of("m-iot", "m-menu-mgmt"));

        controller.create(body, request);

        // 仅超管菜单被剔除，其余授权正常落库
        verify(roleService).create("ORG_ROLE", null, List.of("m-iot"), "000002");
    }

    @Test
    void orgAdminCannotTouchRolesOutsideOwnOrg() {        HttpServletRequest request = orgRequest();
        Role outside = new Role();
        outside.setId("r-x");
        outside.setCode("ORG_ADMIN_000003");
        outside.setOrgCode("000003");
        when(roleService.findById("r-x")).thenReturn(java.util.Optional.of(outside));

        assertThrows(AppException.class, () -> controller.delete("r-x", request));
        verify(roleService, never()).delete(anyString());
    }

    @Test
    void superAdminMayCreatePlatformLevelRole() {
        HttpServletRequest request = superRequest();
        RoleController.SaveRoleRequest body = new RoleController.SaveRoleRequest();
        body.setCode("VIEWER");
        when(roleService.create(anyString(), any(), any(), any())).thenReturn(new Role());

        controller.create(body, request);

        verify(roleService).create("VIEWER", null, null, null);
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
