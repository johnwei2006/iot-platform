package com.iot.platform.security;

import com.iot.platform.controller.AreaController;
import com.iot.platform.controller.GatewayController;
import com.iot.platform.controller.ProductionController;
import com.iot.platform.model.Area;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class RoleInterceptorTest {

    private RoleInterceptor interceptor;

    @BeforeEach
    public void setUp() {
        interceptor = new RoleInterceptor();
    }

    private HandlerMethod handler(String method, Class<?>... paramTypes) throws Exception {
        return new HandlerMethod(new GatewayController(),
                GatewayController.class.getMethod(method, paramTypes));
    }

    private HandlerMethod productionHandler(String method, Class<?>... paramTypes) throws Exception {
        return new HandlerMethod(new ProductionController(),
                ProductionController.class.getMethod(method, paramTypes));
    }

    @Test
    public void adminPassesAnnotatedEndpoint() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/api/devices/d1");
        request.setAttribute("roles", Arrays.asList("ADMIN"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean pass = interceptor.preHandle(request, response, handler("delete", String.class, HttpServletRequest.class));

        assertTrue(pass);
    }

    @Test
    public void nonAdminIsRejected403() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/api/devices/d1");
        request.setAttribute("roles", Arrays.asList("TERMINAL"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean pass = interceptor.preHandle(request, response, handler("delete", String.class, HttpServletRequest.class));

        assertFalse(pass);
        assertEquals(403, response.getStatus());
    }

    @Test
    public void noRolesIsRejected403() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/api/devices/d1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean pass = interceptor.preHandle(request, response, handler("delete", String.class, HttpServletRequest.class));

        assertFalse(pass);
        assertEquals(403, response.getStatus());
    }

    @Test
    public void unannotatedHandlerPasses() throws Exception {
        HandlerMethod listHandler = new HandlerMethod(new GatewayController(),
                GatewayController.class.getMethod("list", String.class, HttpServletRequest.class));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/devices");
        request.setAttribute("roles", Collections.emptyList());

        assertTrue(interceptor.preHandle(request, new MockHttpServletResponse(), listHandler));
    }

    /* ---------- @RequirePerm：按菜单权限点判定 ---------- */

    @Test
    public void requirePermPassesWhenCheckerGrants() throws Exception {
        AdminPermChecker checker = mock(AdminPermChecker.class);
        when(checker.hasAnyPerm(any(), any())).thenReturn(true);
        RoleInterceptor permInterceptor = new RoleInterceptor(checker);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/production/gateways");
        request.setAttribute("roles", Arrays.asList("produce_role"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean pass = permInterceptor.preHandle(request, response, productionHandler("listGateways"));

        assertTrue(pass);
    }

    @Test
    public void requirePermRejects403WhenCheckerDenies() throws Exception {
        AdminPermChecker checker = mock(AdminPermChecker.class);
        when(checker.hasAnyPerm(any(), any())).thenReturn(false);
        RoleInterceptor permInterceptor = new RoleInterceptor(checker);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/production/gateways");
        request.setAttribute("roles", Arrays.asList("orgadmin002"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean pass = permInterceptor.preHandle(request, response, productionHandler("listGateways"));

        assertFalse(pass);
        assertEquals(403, response.getStatus());
    }

    @Test
    public void requirePermWithoutCheckerIsRejectedFailClosed() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/production/gateways");
        request.setAttribute("roles", Arrays.asList("produce_role"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean pass = interceptor.preHandle(request, response, productionHandler("listGateways"));

        assertFalse(pass);
        assertEquals(403, response.getStatus());
    }

    @Test
    public void superAdminBypassesRequirePermWithoutQuerying() throws Exception {
        AdminPermChecker checker = mock(AdminPermChecker.class);
        RoleInterceptor permInterceptor = new RoleInterceptor(checker);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/production/gateways");
        request.setAttribute("roles", Arrays.asList("SUPER_ADMIN"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean pass = permInterceptor.preHandle(request, response, productionHandler("listGateways"));

        assertTrue(pass);
        verify(checker, never()).hasAnyPerm(any(), any());
    }

    @Test
    public void requireRolesStillAppliesWhenNoPermAnnotation() throws Exception {
        AdminPermChecker checker = mock(AdminPermChecker.class);
        when(checker.hasAnyPerm(any(), any())).thenReturn(true);
        RoleInterceptor permInterceptor = new RoleInterceptor(checker);

        MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/api/devices/d1");
        request.setAttribute("roles", Arrays.asList("produce_role"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean pass = permInterceptor.preHandle(request, response,
                handler("delete", String.class, HttpServletRequest.class));

        assertFalse(pass);
        assertEquals(403, response.getStatus());
    }

    /* ---------- 机构管理员角色：ORG_ADMIN 命中本人机构的 ORG_ADMIN_<机构码> ---------- */

    private HandlerMethod areaCreateHandler() throws Exception {
        return new HandlerMethod(new AreaController(),
                AreaController.class.getMethod("create", Area.class, HttpServletRequest.class));
    }

    @Test
    public void orgAdminOfOwnOrgPassesAreaWrite() throws Exception {
        AdminPermChecker checker = mock(AdminPermChecker.class);
        when(checker.isOrgAdminOf("ORG_ADMIN_000002", "000002")).thenReturn(true);
        RoleInterceptor orgInterceptor = new RoleInterceptor(checker);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/areas");
        request.setAttribute("roles", Arrays.asList("ORG_ADMIN_000002"));
        request.setAttribute("org", "000002");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean pass = orgInterceptor.preHandle(request, response, areaCreateHandler());

        assertTrue(pass);
    }

    @Test
    public void orgAdminOfOtherOrgIsRejected403() throws Exception {
        AdminPermChecker checker = mock(AdminPermChecker.class);
        when(checker.isOrgAdminOf("ORG_ADMIN_000003", "000002")).thenReturn(false);
        RoleInterceptor orgInterceptor = new RoleInterceptor(checker);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/areas");
        request.setAttribute("roles", Arrays.asList("ORG_ADMIN_000003"));
        request.setAttribute("org", "000002");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean pass = orgInterceptor.preHandle(request, response, areaCreateHandler());

        assertFalse(pass);
        assertEquals(403, response.getStatus());
    }

    @Test
    public void plainUserCannotWriteArea() throws Exception {
        AdminPermChecker checker = mock(AdminPermChecker.class);
        RoleInterceptor orgInterceptor = new RoleInterceptor(checker);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/areas");
        request.setAttribute("roles", Arrays.asList("produce_role"));
        request.setAttribute("org", "000002");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean pass = orgInterceptor.preHandle(request, response, areaCreateHandler());

        assertFalse(pass);
        assertEquals(403, response.getStatus());
    }

    @Test
    public void orgAdminWithoutCheckerFailsClosed() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/areas");
        request.setAttribute("roles", Arrays.asList("ORG_ADMIN_000002"));
        request.setAttribute("org", "000002");
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean pass = interceptor.preHandle(request, response, areaCreateHandler());

        assertFalse(pass);
        assertEquals(403, response.getStatus());
    }
}
