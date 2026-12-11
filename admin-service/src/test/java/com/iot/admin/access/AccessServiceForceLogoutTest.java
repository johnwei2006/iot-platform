package com.iot.admin.access;

import com.iot.admin.common.AppException;
import com.iot.admin.internal.AuthInternalClient;
import com.iot.admin.mapper.UserAccessMapper;
import com.iot.admin.mapper.UserTokenSessionMapper;
import com.iot.admin.menu.MenuRepository;
import com.iot.admin.org.OrgRepository;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccessServiceForceLogoutTest {

    @Mock
    private UserAccessMapper mapper;
    @Mock
    private UserTokenSessionMapper sessionMapper;
    @Mock
    private MenuRepository menuRepository;
    @Mock
    private OrgRepository orgRepository;
    @Mock
    private AuthInternalClient authClient;
    @Mock
    private IpAddressResolver ipAddressResolver;

    private AccessService service;

    @BeforeEach
    void setUp() {
        service = new AccessService(mapper, sessionMapper, menuRepository, orgRepository,
                authClient, ipAddressResolver);
    }

    @Test
    void superAdminCanRevokeAnyUser() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(true);

        service.forceLogout("user-2", request);

        verify(authClient).revoke("user-2");
    }

    @Test
    void orgAdminCanOnlyRevokeUsersInOwnOrg() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(false);
        when(request.getAttribute("org")).thenReturn("000002");
        AuthInternalClient.UserSummary user = new AuthInternalClient.UserSummary();
        user.setId("user-2");
        user.setOrgCode("00000201");
        when(authClient.listUsers()).thenReturn(new ArrayList<>(List.of(user)));

        service.forceLogout("user-2", request);
        verify(authClient).revoke("user-2");
    }

    @Test
    void orgAdminCannotRevokeUserOutsideOwnOrg() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(false);
        when(request.getAttribute("org")).thenReturn("000002");
        AuthInternalClient.UserSummary user = new AuthInternalClient.UserSummary();
        user.setId("user-3");
        user.setOrgCode("000001");
        when(authClient.listUsers()).thenReturn(new ArrayList<>(List.of(user)));

        assertThrows(AppException.class, () -> service.forceLogout("user-3", request));
        verify(authClient, never()).revoke("user-3");
    }

    @Test
    void superAdminCanRevokeSingleSession() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(true);
        UserTokenSession session = new UserTokenSession();
        session.setId("jti-1");
        session.setUserId("user-2");
        session.setOrgCode("000001");
        when(sessionMapper.selectById("jti-1")).thenReturn(session);

        service.forceLogoutSession("jti-1", request);

        verify(authClient).revokeSession("jti-1");
    }

    @Test
    void orgAdminCannotRevokeSessionOutsideOwnOrg() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("superAdmin")).thenReturn(false);
        when(request.getAttribute("org")).thenReturn("000002");
        UserTokenSession session = new UserTokenSession();
        session.setId("jti-2");
        session.setUserId("user-3");
        session.setOrgCode("000001");
        when(sessionMapper.selectById("jti-2")).thenReturn(session);

        assertThrows(AppException.class, () -> service.forceLogoutSession("jti-2", request));
        verify(authClient, never()).revokeSession("jti-2");
    }
}
