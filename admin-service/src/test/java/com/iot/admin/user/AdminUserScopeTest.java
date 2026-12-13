package com.iot.admin.user;

import com.iot.admin.common.AppException;
import com.iot.admin.config.AdminProperties;
import com.iot.admin.internal.AuthInternalClient;
import com.iot.admin.internal.AuthInternalClient.UserSummary;
import com.iot.admin.org.CreatorOrgResolver;
import com.iot.admin.org.Org;
import com.iot.admin.org.OrgRepository;
import com.iot.admin.role.Role;
import com.iot.admin.role.RoleService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminUserScopeTest {

    @Mock private AuthInternalClient authClient;
    @Mock private RoleService roleService;
    @Mock private OrgRepository orgRepository;

    private AdminUserController controller;

    private UserSummary user(String id, String orgCode) {
        UserSummary u = new UserSummary();
        u.setId(id);
        u.setOrgCode(orgCode);
        return u;
    }

    /** 角色桩：orgCode 为 null 表示平台级角色。 */
    private Role role(String code, String orgCode) {
        Role r = new Role();
        r.setId("r-" + code);
        r.setCode(code);
        r.setName(code);
        r.setOrgCode(orgCode);
        return r;
    }

    private Org org(String code) {
        Org o = new Org();
        o.setId("o-" + code);
        o.setCode(code);
        o.setName("机构" + code);
        return o;
    }

    @BeforeEach
    void setUp() {
        controller = new AdminUserController(authClient, roleService, orgRepository,
                new CreatorOrgResolver(new AdminProperties()));
    }

    @Test
    void orgAdminOnlySeesUsersInOwnOrg() {
        HttpServletRequest http = mock(HttpServletRequest.class);
        when(http.getAttribute("superAdmin")).thenReturn(false);
        when(http.getAttribute("org")).thenReturn("000002");
        when(authClient.listUsers()).thenReturn(new ArrayList<>(Arrays.asList(
                user("u1", "000001"), user("u2", "000002"), user("u3", "00000201"))));

        List<UserSummary> result = controller.list(http).getData();

        assertEquals(Arrays.asList("u2", "u3"),
                result.stream().map(UserSummary::getId).collect(Collectors.toList()));
    }

    @Test
    void orgAdminCannotAssignOrgOrRoles() {
        HttpServletRequest http = mock(HttpServletRequest.class);
        when(http.getAttribute("superAdmin")).thenReturn(false);

        AppException error = assertThrows(AppException.class,
                () -> controller.assign("u2", new AdminUserController.AssignRequest(), http));

        assertTrue(error.getMessage().contains("仅平台超级管理员"));
        verifyNoInteractions(authClient);
    }

    @Test
    void createRequiresExactlyOneRole() {
        HttpServletRequest http = mock(HttpServletRequest.class);
        when(http.getAttribute("superAdmin")).thenReturn(true);
        AdminUserController.CreateUserRequest request = new AdminUserController.CreateUserRequest();
        request.setUsername("new-user");
        request.setPassword("12345678");
        request.setRoles(Arrays.asList("R1", "R2"));

        assertThrows(AppException.class, () -> controller.create(request, http));

        verify(authClient, never()).createUserWithSource(anyString(), anyString(), anyList(),
                anyString(), anyString());
    }

    @Test
    void createRejectsUnknownRoleCode() {
        HttpServletRequest http = mock(HttpServletRequest.class);
        when(http.getAttribute("superAdmin")).thenReturn(true);
        when(roleService.findByCodes(List.of("NOT_EXIST"))).thenReturn(List.of());
        AdminUserController.CreateUserRequest request = new AdminUserController.CreateUserRequest();
        request.setUsername("new-user");
        request.setPassword("12345678");
        request.setRoles(List.of("NOT_EXIST"));

        AppException error = assertThrows(AppException.class, () -> controller.create(request, http));

        assertTrue(error.getMessage().contains("角色不存在"));
        verify(authClient, never()).createUserWithSource(anyString(), anyString(), anyList(),
                anyString(), anyString());
    }

    @Test
    void createWritesSuperAdminSourceAndSingleRole() {
        HttpServletRequest http = mock(HttpServletRequest.class);
        when(http.getAttribute("superAdmin")).thenReturn(true);
        when(http.getAttribute("org")).thenReturn("000001");
        when(http.getAttribute("subject")).thenReturn("sysadmin");
        AdminUserController.CreateUserRequest request = new AdminUserController.CreateUserRequest();
        request.setUsername("hq-user");
        request.setPassword("12345678");
        request.setRoles(List.of("HQ_ROLE"));
        when(roleService.findByCodes(List.of("HQ_ROLE"))).thenReturn(List.of(role("HQ_ROLE", "000001")));
        when(orgRepository.findByCode("000001")).thenReturn(Optional.of(org("000001")));
        UserSummary created = user("u9", null);
        when(authClient.createUserWithSource("hq-user", "12345678",
                List.of("HQ_ROLE"), "sysadmin", "SUPER_ADMIN")).thenReturn(created);
        when(authClient.syncIdentity("u9", "o-000001", "000001")).thenReturn(created);

        assertEquals("u9", controller.create(request, http).getData().getId());

        verify(authClient).createUserWithSource("hq-user", "12345678",
                List.of("HQ_ROLE"), "sysadmin", "SUPER_ADMIN");
        // 超管创建的用户归属总部（000001），不再是无机构
        verify(authClient).syncIdentity("u9", "o-000001", "000001");
    }

    @Test
    void orgAdminSelectsOwnOrgRole() {
        HttpServletRequest http = mock(HttpServletRequest.class);
        when(http.getAttribute("superAdmin")).thenReturn(false);
        when(http.getAttribute("org")).thenReturn("000002");
        when(http.getAttribute("subject")).thenReturn("orgadmin002");
        AdminUserController.CreateUserRequest request = new AdminUserController.CreateUserRequest();
        request.setUsername("operator001");
        request.setPassword("12345678");
        request.setRoles(List.of("OPERATOR_000002"));
        when(roleService.findByCodes(List.of("OPERATOR_000002")))
                .thenReturn(List.of(role("OPERATOR_000002", "000002")));
        when(orgRepository.findByCode("000002")).thenReturn(Optional.of(org("000002")));
        UserSummary created = user("u10", null);
        when(authClient.createUserWithSource("operator001", "12345678",
                List.of("OPERATOR_000002"), "orgadmin002", "ORG_ADMIN")).thenReturn(created);
        when(authClient.syncIdentity("u10", "o-000002", "000002")).thenReturn(created);

        assertEquals("u10", controller.create(request, http).getData().getId());

        verify(authClient).syncIdentity("u10", "o-000002", "000002");
    }

    @Test
    void orgAdminCannotSelectRoleOfOtherOrg() {
        HttpServletRequest http = mock(HttpServletRequest.class);
        when(http.getAttribute("superAdmin")).thenReturn(false);
        when(http.getAttribute("org")).thenReturn("000002");
        AdminUserController.CreateUserRequest request = new AdminUserController.CreateUserRequest();
        request.setUsername("operator002");
        request.setPassword("12345678");
        request.setRoles(List.of("OPERATOR_000003"));
        when(roleService.findByCodes(List.of("OPERATOR_000003")))
                .thenReturn(List.of(role("OPERATOR_000003", "000003")));

        AppException error = assertThrows(AppException.class, () -> controller.create(request, http));

        assertTrue(error.getMessage().contains("只能选择本机构的角色"));
        verify(authClient, never()).createUserWithSource(anyString(), anyString(), anyList(),
                anyString(), anyString());
    }

    @Test
    void orgAdminCannotSelectPlatformLevelRole() {
        HttpServletRequest http = mock(HttpServletRequest.class);
        when(http.getAttribute("superAdmin")).thenReturn(false);
        when(http.getAttribute("org")).thenReturn("000002");
        AdminUserController.CreateUserRequest request = new AdminUserController.CreateUserRequest();
        request.setUsername("operator003");
        request.setPassword("12345678");
        request.setRoles(List.of("SUPER_ADMIN"));
        when(roleService.findByCodes(List.of("SUPER_ADMIN")))
                .thenReturn(List.of(role("SUPER_ADMIN", null)));

        AppException error = assertThrows(AppException.class, () -> controller.create(request, http));

        assertTrue(error.getMessage().contains("平台级角色"));
        verify(authClient, never()).createUserWithSource(anyString(), anyString(), anyList(),
                anyString(), anyString());
    }

    @Test
    void superAdminMaySelectPlatformLevelRole() {
        HttpServletRequest http = mock(HttpServletRequest.class);
        when(http.getAttribute("superAdmin")).thenReturn(true);
        when(http.getAttribute("org")).thenReturn("000001");
        when(http.getAttribute("subject")).thenReturn("sysadmin");
        AdminUserController.CreateUserRequest request = new AdminUserController.CreateUserRequest();
        request.setUsername("root-admin");
        request.setPassword("12345678");
        request.setRoles(List.of("SUPER_ADMIN"));
        when(roleService.findByCodes(List.of("SUPER_ADMIN")))
                .thenReturn(List.of(role("SUPER_ADMIN", null)));
        when(orgRepository.findByCode("000001")).thenReturn(Optional.of(org("000001")));
        UserSummary created = user("u11", null);
        when(authClient.createUserWithSource("root-admin", "12345678",
                List.of("SUPER_ADMIN"), "sysadmin", "SUPER_ADMIN")).thenReturn(created);
        when(authClient.syncIdentity("u11", "o-000001", "000001")).thenReturn(created);

        assertEquals("u11", controller.create(request, http).getData().getId());

        verify(authClient).syncIdentity("u11", "o-000001", "000001");
    }

    @Test
    void superAdminCannotSelectRoleOfOtherOrg() {
        HttpServletRequest http = mock(HttpServletRequest.class);
        when(http.getAttribute("superAdmin")).thenReturn(true);
        when(http.getAttribute("org")).thenReturn("000001");
        AdminUserController.CreateUserRequest request = new AdminUserController.CreateUserRequest();
        request.setUsername("orgadmin003");
        request.setPassword("12345678");
        request.setRoles(List.of("ORG_ADMIN_000003"));
        when(roleService.findByCodes(List.of("ORG_ADMIN_000003")))
                .thenReturn(List.of(role("ORG_ADMIN_000003", "000003")));

        AppException error = assertThrows(AppException.class, () -> controller.create(request, http));

        assertTrue(error.getMessage().contains("只能选择本机构的角色"));
        verify(authClient, never()).createUserWithSource(anyString(), anyString(), anyList(),
                anyString(), anyString());
    }

    @Test
    void deleteRejectsSuperAdminCreatedOrgAdmin() {
        UserSummary target = user("u2", "000002");
        target.setUsername("orgadmin002");
        target.setRoles(List.of("ORG_ADMIN_000002"));
        target.setCreateSource("SUPER_ADMIN");
        when(authClient.listUsers()).thenReturn(new ArrayList<>(List.of(target)));
        HttpServletRequest http = mock(HttpServletRequest.class);
        when(http.getAttribute("superAdmin")).thenReturn(false);
        when(http.getAttribute("org")).thenReturn(null);
        when(http.getAttribute("subject")).thenReturn("sysadmin");

        AppException error = assertThrows(AppException.class, () -> controller.delete("u2", http));

        assertTrue(error.getMessage().contains("机构管理员不可删除"));
        verify(authClient, never()).deleteUser("u2");
    }

    @Test
    void deleteAllowsOrgAdminCreatedUserInScope() {
        UserSummary target = user("u2", "00000201");
        target.setUsername("operator001");
        target.setRoles(List.of("OPERATOR"));
        target.setCreateSource("ORG_ADMIN");
        when(authClient.listUsers()).thenReturn(new ArrayList<>(List.of(target)));
        HttpServletRequest http = mock(HttpServletRequest.class);
        when(http.getAttribute("superAdmin")).thenReturn(false);
        when(http.getAttribute("org")).thenReturn("000002");
        when(http.getAttribute("subject")).thenReturn("orgadmin002");

        controller.delete("u2", http);

        verify(authClient).deleteUser("u2");
    }
}
