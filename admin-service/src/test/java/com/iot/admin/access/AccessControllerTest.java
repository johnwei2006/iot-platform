package com.iot.admin.access;

import com.iot.admin.common.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccessControllerTest {

    @Mock
    private AccessService accessService;

    private AccessController controller;

    @BeforeEach
    void setUp() {
        controller = new AccessController(accessService);
    }

    @Test
    void reportUsesJwtIdentityNotRequestBody() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("subject")).thenReturn("user-1");
        when(request.getAttribute("org")).thenReturn("000002");
        when(request.getAttribute("jti")).thenReturn("jti-1");
        when(request.getHeader("X-Forwarded-For")).thenReturn("222.128.81.18, 10.0.0.1");

        AccessController.ReportRequest body = new AccessController.ReportRequest();
        body.setMenuId("menu-1");
        body.setPath("/iot/gateways");
        controller.report(body, request);

        ArgumentCaptor<String> ip = ArgumentCaptor.forClass(String.class);
        verify(accessService).record(eq("user-1"), eq("000002"), eq("menu-1"),
                eq("/iot/gateways"), ip.capture(), eq("jti-1"));
        assertEquals("222.128.81.18", ip.getValue());
    }

    @Test
    void queryScopesOrgAdminToOwnOrg() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(false);
        when(request.getAttribute("org")).thenReturn("000002");
        when(accessService.query(any(), any(), any(), any(), anyString(), anyInt(), anyInt()))
                .thenReturn(new AccessService.PageResult(java.util.List.of(), 0));

        ApiResponse<AccessService.PageResult> response =
                controller.list(null, null, null, null, 1, 20, request);

        assertEquals(200, response.getCode());
        verify(accessService).query(isNull(), isNull(), isNull(), isNull(), eq("000002"), eq(1), eq(20));
    }

    @Test
    void querySuperAdminSeesAllOrgs() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(true);
        when(accessService.query(any(), any(), any(), any(), isNull(), anyInt(), anyInt()))
                .thenReturn(new AccessService.PageResult(java.util.List.of(), 0));

        controller.list(null, null, null, null, 3, 50, request);

        verify(accessService).query(isNull(), isNull(), isNull(), isNull(), isNull(), eq(3), eq(50));
    }

    @Test
    void sessionsUseOrgScopeAndDefaultPageSize() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(false);
        when(request.getAttribute("org")).thenReturn("000002");
        when(accessService.querySessions(any(), anyString(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(new AccessService.SessionsResult(java.util.List.of(), 0));

        controller.sessions("yngk", 2, 0, request);

        verify(accessService).querySessions("yngk", "000002", 2, 1);
    }

    @Test
    void revokeDelegatesToService() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        AccessController.RevokeRequest body = new AccessController.RevokeRequest();
        body.setUserId("user-2");

        controller.revoke(body, request);

        verify(accessService).forceLogout("user-2", request);
    }

    @Test
    void pageSizeIsClamped() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(true);
        when(accessService.query(any(), any(), any(), any(), isNull(), anyInt(), anyInt()))
                .thenReturn(new AccessService.PageResult(java.util.List.of(), 0));

        controller.list(null, null, null, null, 0, 500, request);

        verify(accessService).query(isNull(), isNull(), isNull(), isNull(), isNull(), eq(1), eq(100));
    }
}
