package com.iot.admin.me;

import com.iot.admin.menu.Menu;
import com.iot.admin.menu.MenuService;
import com.iot.admin.parameter.ParameterService;
import com.iot.admin.org.Org;
import com.iot.admin.org.OrgRepository;
import com.iot.admin.product.ProductPermissionResolver;
import com.iot.admin.role.Role;
import com.iot.admin.role.RoleService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MeControllerTest {

    @Mock private MenuService menuService;
    @Mock private RoleService roleService;
    @Mock private OrgRepository orgRepository;
    @Mock private ProductPermissionResolver permissionResolver;
    @Mock private ParameterService parameterService;

    private MeController controller;

    private static final List<String> BRAND_CODES = List.of("010006", "010007", "020001");

    @BeforeEach
    void setUp() {
        controller = new MeController(menuService, roleService, orgRepository,
                permissionResolver, parameterService);

        Role role = new Role();
        role.setMenuIds(new ArrayList<String>(List.of("m1")));
        when(roleService.findByCodes(List.of("ORG_ADMIN"))).thenReturn(List.of(role));

        Menu menu = new Menu();
        menu.setId("m1");
        when(permissionResolver.resolve("000002", false, List.of("m1")))
                .thenReturn(new ProductPermissionResolver.Resolved(List.of(), List.of(menu), List.of()));
        when(menuService.treeOf(List.of("m1"))).thenReturn(List.of());

        Org org = new Org();
        org.setCode("000002");
        org.setName("测试一级机构");
        when(orgRepository.findByCode("000002")).thenReturn(Optional.of(org));
    }

    private HttpServletRequest request() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("subject")).thenReturn("u1");
        when(request.getAttribute("roles")).thenReturn(List.of("ORG_ADMIN"));
        when(request.getAttribute("org")).thenReturn("000002");
        when(request.getAttribute("superAdmin")).thenReturn(false);
        return request;
    }

    @Test
    @SuppressWarnings("unchecked")
    void meReturnsBrandParameters() {
        Map<String, String> params = Map.of(
                "010006", "新平台名称",
                "010007", "https://cdn.example.com/logo.png",
                "020001", "16");
        when(parameterService.resolveEffective(eq("000002"), eq(BRAND_CODES))).thenReturn(params);

        Map<String, Object> data = controller.me(request()).getData();

        assertEquals(params, data.get("parameters"));
        assertEquals("000002", ((Map<String, Object>) data.get("user")).get("orgCode"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void meCarriesOrgLocationCoordinates() {
        Org org = new Org();
        org.setCode("000002");
        org.setName("测试一级机构");
        org.setLongitude("116.397428");
        org.setLatitude("39.909230");
        when(orgRepository.findByCode("000002")).thenReturn(Optional.of(org));

        Map<String, Object> user = (Map<String, Object>) controller.me(request()).getData().get("user");

        assertEquals("116.397428", user.get("orgLongitude"));
        assertEquals("39.909230", user.get("orgLatitude"));
        assertEquals("测试一级机构", user.get("orgName"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void meWithoutOrgLocationKeepsCoordinatesNull() {
        Map<String, Object> user = (Map<String, Object>) controller.me(request()).getData().get("user");

        assertNull(user.get("orgLongitude"));
        assertNull(user.get("orgLatitude"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void meFailsSoftWhenBrandParameterLookupFails() {
        when(parameterService.resolveEffective(eq("000002"), eq(BRAND_CODES)))
                .thenThrow(new IllegalStateException("db schema drift"));

        Map<String, Object> data = controller.me(request()).getData();

        assertTrue(((Map<String, String>) data.get("parameters")).isEmpty());
        assertTrue(data.containsKey("menus"));
        assertEquals("000002", ((Map<String, Object>) data.get("user")).get("orgCode"));
    }
}
