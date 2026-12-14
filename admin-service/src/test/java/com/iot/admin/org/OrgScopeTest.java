package com.iot.admin.org;

import com.iot.admin.common.AppException;
import com.iot.admin.internal.AuthInternalClient;
import com.iot.admin.parameter.ParameterService;
import com.iot.admin.product.ProductService;
import com.iot.admin.role.RoleService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrgScopeTest {

    @Mock private OrgService orgService;
    @Mock private OrgRepository orgRepository;
    @Mock private AuthInternalClient authClient;
    @Mock private ProductService productService;
    @Mock private RoleService roleService;
    @Mock private OrgCodeAllocator allocator;
    @Mock private ParameterService parameterService;

    private OrgController controller;

    private Org org(String id, String code) {
        Org o = new Org();
        o.setId(id);
        o.setCode(code);
        return o;
    }

    @BeforeEach
    void setUp() {
        controller = new OrgController(orgService, orgRepository, authClient, productService, roleService, allocator,
                parameterService);
    }

    private HttpServletRequest orgAdmin() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(false);
        when(request.getAttribute("org")).thenReturn("000002");
        return request;
    }

    private HttpServletRequest superAdmin() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(true);
        return request;
    }

    @Test
    void orgAdminListIsScopedToOwnOrgAndChildren() {
        when(orgService.listAll()).thenReturn(new java.util.ArrayList<>(Arrays.asList(
                org("o1", "000001"), org("o2", "000002"), org("o3", "00000201"))));

        List<Org> result = controller.list(orgAdmin()).getData();

        assertEquals(Arrays.asList("000002", "00000201"),
                result.stream().map(Org::getCode).collect(java.util.stream.Collectors.toList()));
    }

    @Test
    void orgAdminCannotUpdateOtherOrg() {
        when(orgRepository.findById("o1")).thenReturn(Optional.of(org("o1", "000001")));
        OrgController.UpdateOrgRequest body = new OrgController.UpdateOrgRequest();
        body.setName("hacked");

        assertThrows(AppException.class, () -> controller.update("o1", body, orgAdmin()));
    }

    private OrgController.CreateOrgRequest createBody(String code, String name) {
        OrgController.CreateOrgRequest body = new OrgController.CreateOrgRequest();
        body.setCode(code);
        body.setName(name);
        return body;
    }

    @Test
    void orgAdminCanCreateChildWithinOwnScope() {
        when(orgService.parentCodeOf("00000201")).thenReturn("000002");
        when(orgService.create("00000201", "二级机构", null, null, null, null, null))
                .thenReturn(org("o3", "00000201"));

        Org result = controller.create(createBody("00000201", "二级机构"), orgAdmin()).getData();

        assertEquals("00000201", result.getCode());
        verify(orgService).create("00000201", "二级机构", null, null, null, null, null);
    }

    @Test
    void orgAdminCannotCreateChildOutsideOwnScope() {
        when(orgService.parentCodeOf("00000101")).thenReturn("000001");

        assertThrows(AppException.class,
                () -> controller.create(createBody("00000101", "其他机构"), orgAdmin()));
        verify(orgService, never()).create("00000101", "其他机构", null, null, null, null, null);
    }

    @Test
    void orgAdminCannotCreateTopLevelOrg() {
        when(orgService.parentCodeOf("000003")).thenReturn(null);

        assertThrows(AppException.class,
                () -> controller.create(createBody("000003", "一级机构"), orgAdmin()));
        verify(orgService, never()).create("000003", "一级机构", null, null, null, null, null);
    }

    @Test
    void orgAdminWithoutOrgClaimCannotCreate() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(false);
        when(request.getAttribute("org")).thenReturn(null);

        assertThrows(AppException.class,
                () -> controller.create(createBody("00000201", "二级机构"), request));
        verify(orgService, never()).create("00000201", "二级机构", null, null, null, null, null);
    }

    @Test
    void nextCodeScopesOrgAdminToOwnChildren() {
        HttpServletRequest admin = orgAdmin();
        assertThrows(AppException.class, () -> controller.nextCode(null, admin));
        assertThrows(AppException.class, () -> controller.nextCode("000001", admin));

        when(allocator.allocateChild("000002")).thenReturn("00000205");
        String code = controller.nextCode("000002", admin).getData().get("code");
        assertEquals("00000205", code);
    }

    @Test
    void orgAdminCanDeleteChildOrgWithinOwnScope() {
        when(orgRepository.findById("o3")).thenReturn(Optional.of(org("o3", "00000201")));

        controller.delete("o3", orgAdmin());

        verify(orgService).delete(eq("o3"), any());
    }

    @Test
    void orgAdminCannotDeleteOwnOrg() {
        when(orgRepository.findById("o2")).thenReturn(Optional.of(org("o2", "000002")));

        assertThrows(AppException.class, () -> controller.delete("o2", orgAdmin()));
        verify(orgService, never()).delete(anyString(), any());
    }

    @Test
    void orgAdminCannotDeleteOtherOrg() {
        when(orgRepository.findById("o1")).thenReturn(Optional.of(org("o1", "000001")));

        assertThrows(AppException.class, () -> controller.delete("o1", orgAdmin()));
        verify(orgService, never()).delete(anyString(), any());
    }

    @Test
    void superAdminCanDeleteAnyOrg() {
        when(orgRepository.findById("o1")).thenReturn(Optional.of(org("o1", "000001")));

        controller.delete("o1", superAdmin());

        verify(orgService).delete(eq("o1"), any());
    }

    @Test
    void deleteClearsRelatedProductAndParameterRows() {
        when(orgRepository.findById("o3")).thenReturn(Optional.of(org("o3", "00000201")));

        controller.delete("o3", orgAdmin());

        verify(productService).clearOrgProducts("o3");
        verify(parameterService).clearOrgParameters("o3");
    }
}
