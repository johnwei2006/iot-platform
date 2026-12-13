package com.iot.admin.org;

import com.iot.admin.common.AppException;
import com.iot.admin.internal.AuthInternalClient;
import com.iot.admin.parameter.ParameterService;
import com.iot.admin.product.ProductService;
import com.iot.admin.role.Role;
import com.iot.admin.role.RoleService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 创建机构全流程：建机构 → 分配产品（必选）→ 机构专属管理员角色 → 管理员账号绑定。 */
@ExtendWith(MockitoExtension.class)
class OrgControllerCreateWithAdminTest {

    @Mock private OrgService orgService;
    @Mock private OrgRepository orgRepository;
    @Mock private AuthInternalClient authClient;
    @Mock private ProductService productService;
    @Mock private RoleService roleService;
    @Mock private ParameterService parameterService;

    private OrgController controller;

    @BeforeEach
    void setUp() {
        controller = new OrgController(orgService, orgRepository, authClient, productService, roleService,
                mock(OrgCodeAllocator.class), parameterService);
    }

    private HttpServletRequest superAdmin() {
        // createWithAdmin 不走 scope 判定，仅 AdminAuditLogger 读取 "subject"（未 stub 时返回 null → "unknown"）
        return mock(HttpServletRequest.class);
    }

    /** 带 superAdmin 标记的请求（delete 走 scope 判定）；AuditLogger 读取 "subject" 同样放行。 */
    private HttpServletRequest superAdminRequest() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        lenient().when(request.getAttribute("superAdmin")).thenReturn(true);
        lenient().when(request.getAttribute("subject")).thenReturn("sysadmin");
        return request;
    }

    private OrgController.CreateOrgWithAdminRequest body(String adminUsername, String adminPassword,
                                                         List<String> productIds) {
        OrgController.CreateOrgWithAdminRequest body = new OrgController.CreateOrgWithAdminRequest();
        body.setCode("000003");
        body.setName("测试机构");
        body.setProductIds(productIds);
        body.setAdminUsername(adminUsername);
        body.setAdminPassword(adminPassword);
        return body;
    }

    private Role orgRole() {
        Role role = new Role();
        role.setId("r-000003");
        role.setCode("ORG_ADMIN_000003");
        role.setName("测试机构管理员");
        return role;
    }

    @Test
    void createWithAdminProvisionsOrgProductsRoleAndAdmin() {
        Org org = new Org();
        org.setId("o3");
        org.setCode("000003");
        org.setName("测试机构");
        Role role = orgRole();
        AuthInternalClient.UserSummary admin = new AuthInternalClient.UserSummary();
        admin.setId("u9");
        admin.setUsername("orgadmin003");

        when(orgService.create("000003", "测试机构", null, null, null)).thenReturn(org);
        when(productService.assignOrgProducts("o3", List.of("p-iot", "p-farm")))
                .thenReturn(List.of("p-iot", "p-farm"));
        when(productService.allowedMenuIdsForOrg("000003")).thenReturn(Set.of("m-1", "m-2"));
        when(roleService.syncOrgAdminRole("000003", "测试机构", Set.of("m-1", "m-2"))).thenReturn(role);
        when(authClient.createUserWithSource("orgadmin003", "12345687",
                List.of("ORG_ADMIN_000003"), "unknown", "SUPER_ADMIN")).thenReturn(admin);

        Org result = controller.createWithAdmin(body("orgadmin003", "12345687", List.of("p-iot", "p-farm")),
                superAdmin()).getData();

        assertNotNull(result);
        assertEquals("000003", result.getCode());
        verify(productService).assignOrgProducts("o3", List.of("p-iot", "p-farm"));
        verify(roleService).syncOrgAdminRole("000003", "测试机构", Set.of("m-1", "m-2"));
        verify(authClient).createUserWithSource("orgadmin003", "12345687",
                List.of("ORG_ADMIN_000003"), "unknown", "SUPER_ADMIN");
        verify(authClient).syncIdentity("u9", "o3", "000003");
    }

    @Test
    void missingProductsRejectedBeforeAnythingCreated() {
        assertThrows(AppException.class,
                () -> controller.createWithAdmin(body("orgadmin003", "12345687", List.of()), superAdmin()));
        verify(orgService, never()).create(anyString(), anyString(), anyString(), anyString(), anyString());
        verify(authClient, never()).createUserWithSource(anyString(), anyString(), anyList(), anyString(), anyString());
    }

    @Test
    void shortPasswordRejectedBeforeAnythingCreated() {
        assertThrows(AppException.class,
                () -> controller.createWithAdmin(body("orgadmin003", "1234567", List.of("p-iot")), superAdmin()));
        verify(orgService, never()).create(anyString(), anyString(), anyString(), anyString(), anyString());
        verify(authClient, never()).createUserWithSource(anyString(), anyString(), anyList(), anyString(), anyString());
    }

    @Test
    void blankUsernameRejectedBeforeAnythingCreated() {
        assertThrows(AppException.class,
                () -> controller.createWithAdmin(body("  ", "12345687", List.of("p-iot")), superAdmin()));
        verify(orgService, never()).create(anyString(), anyString(), anyString(), anyString(), anyString());
        verify(authClient, never()).createUserWithSource(anyString(), anyString(), anyList(), anyString(), anyString());
    }

    @Test
    void deleteCleansUpOrgAdminRole() {
        Org org = new Org();
        org.setId("o3");
        org.setCode("000003");
        Role role = orgRole();
        when(orgRepository.findById("o3")).thenReturn(Optional.of(org));
        when(roleService.findOrgAdminRole("000003")).thenReturn(Optional.of(role));

        controller.delete("o3", superAdminRequest());

        verify(orgService).delete(eq("o3"), any());
        verify(roleService).delete("r-000003");
    }
}
