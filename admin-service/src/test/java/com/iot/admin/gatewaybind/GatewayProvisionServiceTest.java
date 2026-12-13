package com.iot.admin.gatewaybind;

import com.iot.admin.common.AppException;
import com.iot.admin.internal.AuthInternalClient;
import com.iot.admin.internal.AuthInternalClient.UserSummary;
import com.iot.admin.internal.PlatformInternalClient;
import com.iot.admin.internal.PlatformInternalClient.GatewaySummary;
import com.iot.admin.org.Org;
import com.iot.admin.org.OrgCodeAllocator;
import com.iot.admin.org.OrgService;
import com.iot.admin.product.Product;
import com.iot.admin.product.ProductRepository;
import com.iot.admin.product.ProductService;
import com.iot.admin.role.Role;
import com.iot.admin.role.RoleService;
import com.iot.api.auth.WechatOpenIdentity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.Mockito;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 微信扫码开通编排单测：四分支与调用顺序。 */
public class GatewayProvisionServiceTest {

    private AuthInternalClient authClient;
    private PlatformInternalClient platformClient;
    private OrgService orgService;
    private OrgCodeAllocator orgCodeAllocator;
    private ProductRepository productRepository;
    private ProductService productService;
    private RoleService roleService;
    private GatewayBindTokenResolver tokenResolver;
    private GatewayProvisionService service;

    @BeforeEach
    public void setUp() {
        authClient = mock(AuthInternalClient.class);
        platformClient = mock(PlatformInternalClient.class);
        orgService = mock(OrgService.class);
        orgCodeAllocator = mock(OrgCodeAllocator.class);
        productRepository = mock(ProductRepository.class);
        productService = mock(ProductService.class);
        roleService = mock(RoleService.class);
        tokenResolver = mock(GatewayBindTokenResolver.class);
        when(tokenResolver.resolve(anyString())).thenAnswer(inv -> inv.getArgument(0));
        service = new GatewayProvisionService(authClient, platformClient, orgService,
                orgCodeAllocator, productRepository, productService, roleService, tokenResolver);
    }

    private WechatOpenIdentity identity(String openid) {
        return WechatOpenIdentity.of(openid, "union-1");
    }

    private GatewaySummary gateway(String orgCode) {
        GatewaySummary gateway = new GatewaySummary();
        gateway.setId("gw-id");
        gateway.setDeviceId("GW0001");
        gateway.setName("测试网关");
        gateway.setOrgCode(orgCode);
        return gateway;
    }

    private UserSummary user(String id, String orgCode) {
        UserSummary user = new UserSummary();
        user.setId(id);
        user.setUsername("wx_user");
        user.setOrgCode(orgCode);
        return user;
    }

    private Org org() {
        Org org = new Org();
        org.setId("org-1");
        org.setCode("000006");
        org.setName("微信机构-abcd");
        return org;
    }

    private Role role() {
        Role role = new Role();
        role.setCode("ORG_ADMIN_000006");
        return role;
    }

    private void stubProducts() {
        Product sys = new Product();
        sys.setId("prod-sys");
        Product iot = new Product();
        iot.setId("prod-iot");
        when(productRepository.findByCode("SYS")).thenReturn(Optional.of(sys));
        when(productRepository.findByCode("IOT")).thenReturn(Optional.of(iot));
        when(productService.assignOrgProducts(anyString(), anyList())).thenReturn(List.of("prod-sys", "prod-iot"));
        when(productService.allowedMenuIdsForOrg(anyString())).thenReturn(java.util.Set.of("m1"));
        when(roleService.syncOrgAdminRole(anyString(), anyString(), any())).thenReturn(role());
    }

    @Test
    public void newOpenidProvisionsOrgAndBindsGateway() {
        stubProducts();
        when(authClient.resolveWechatOpenid("code-1")).thenReturn(identity("openid12345678abcd"));
        when(platformClient.getGateway("GW0001")).thenReturn(gateway(null));
        when(authClient.findUserByOpenid("openid12345678abcd")).thenReturn(null);
        when(orgCodeAllocator.allocate()).thenReturn("000006");
        when(orgService.create(eq("000006"), anyString(), isNull(), isNull(), isNull())).thenReturn(org());
        when(authClient.createUser(anyString(), anyString(), anyList(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(user("user-1", "000006"));

        Map<String, Object> result = service.confirmBind("code-1", "GW0001", "state-1");

        assertEquals("000006", result.get("orgCode"));
        assertEquals(true, result.get("provisioned"));
        InOrder inOrder = Mockito.inOrder(orgCodeAllocator, orgService, productService, roleService,
                authClient, platformClient);
        inOrder.verify(orgCodeAllocator).allocate();
        inOrder.verify(orgService).create(eq("000006"), anyString(), isNull(), isNull(), isNull());
        inOrder.verify(productService).assignOrgProducts(eq("org-1"), eq(List.of("prod-sys", "prod-iot")));
        inOrder.verify(roleService).syncOrgAdminRole(eq("000006"), anyString(), eq(java.util.Set.of("m1")));
        inOrder.verify(authClient).createUser(anyString(), anyString(), eq(List.of("ORG_ADMIN_000006")),
                eq("openid12345678abcd"), eq("union-1"), anyString(), eq("WECHAT"));
        inOrder.verify(authClient).syncIdentity(eq("user-1"), eq("org-1"), eq("000006"));
        inOrder.verify(platformClient).bindGateway(eq("GW0001"), eq("000006"), eq("WECHAT"),
                eq("openid12345678abcd"));
    }

    @Test
    public void existingUserWithOrgBindsWithoutProvisioning() {
        when(authClient.resolveWechatOpenid("code-1")).thenReturn(identity("openid-1"));
        when(platformClient.getGateway("GW0001")).thenReturn(gateway(null));
        when(authClient.findUserByOpenid("openid-1")).thenReturn(user("user-1", "000002"));

        Map<String, Object> result = service.confirmBind("code-1", "GW0001", "state-1");

        assertEquals("000002", result.get("orgCode"));
        assertEquals(false, result.get("provisioned"));
        verify(platformClient).bindGateway("GW0001", "000002", "WECHAT", "openid-1");
        verify(orgCodeAllocator, never()).allocate();
        verify(orgService, never()).create(anyString(), anyString(), any(), any(), any());
    }

    @Test
    public void existingUserWithoutOrgRejected() {
        when(authClient.resolveWechatOpenid("code-1")).thenReturn(identity("openid-1"));
        when(platformClient.getGateway("GW0001")).thenReturn(gateway(null));
        when(authClient.findUserByOpenid("openid-1")).thenReturn(user("user-1", null));

        AppException e = assertThrows(AppException.class,
                () -> service.confirmBind("code-1", "GW0001", "state-1"));
        assertTrue(e.getMessage().contains("WECHAT_NO_ORG_USER"));
        verify(platformClient, never()).bindGateway(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    public void alreadyBoundGatewayRejected() {
        when(authClient.resolveWechatOpenid("code-1")).thenReturn(identity("openid-1"));
        when(platformClient.getGateway("GW0001")).thenReturn(gateway("000002"));

        AppException e = assertThrows(AppException.class,
                () -> service.confirmBind("code-1", "GW0001", "state-1"));
        assertTrue(e.getMessage().contains("已被绑定"));
        verify(authClient, never()).findUserByOpenid(anyString());
    }

    @Test
    public void missingParamsRejected() {
        assertThrows(AppException.class, () -> service.confirmBind("", "GW0001", "state-1"));
        assertThrows(AppException.class, () -> service.confirmBind("code-1", "", "state-1"));
        assertThrows(AppException.class, () -> service.confirmBind("code-1", "GW0001", ""));
    }

    // ===== scanBind（小程序扫码绑定统一入口） =====

    @Test
    public void scanBindMissingParamsRejected() {
        assertThrows(AppException.class, () -> service.scanBind("", "GW0001"));
        assertThrows(AppException.class, () -> service.scanBind("code-1", ""));
    }

    @Test
    public void scanBindBoundSameOrgReturnsBoundSelf() {
        when(authClient.resolveMiniOpenid("code-1")).thenReturn(identity("openid-1"));
        when(platformClient.getGateway("GW0001")).thenReturn(gateway("000002"));
        when(authClient.findUserByOpenid("openid-1")).thenReturn(user("user-1", "000002"));

        Map<String, Object> result = service.scanBind("code-1", "GW0001");

        assertEquals("BOUND_SELF", result.get("result"));
        assertEquals("000002", result.get("orgCode"));
        verify(platformClient, never()).bindGateway(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    public void scanBindBoundOtherOrgReturnsBoundOther() {
        when(authClient.resolveMiniOpenid("code-1")).thenReturn(identity("openid-1"));
        when(platformClient.getGateway("GW0001")).thenReturn(gateway("000002"));
        when(authClient.findUserByOpenid("openid-1")).thenReturn(user("user-1", "000003"));

        Map<String, Object> result = service.scanBind("code-1", "GW0001");

        assertEquals("BOUND_OTHER", result.get("result"));
        assertEquals(null, result.get("orgCode"));
        verify(platformClient, never()).bindGateway(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    public void scanBindBoundUnknownUserReturnsBoundOther() {
        when(authClient.resolveMiniOpenid("code-1")).thenReturn(identity("openid-1"));
        when(platformClient.getGateway("GW0001")).thenReturn(gateway("000002"));
        when(authClient.findUserByOpenid("openid-1")).thenReturn(null);

        Map<String, Object> result = service.scanBind("code-1", "GW0001");

        assertEquals("BOUND_OTHER", result.get("result"));
        verify(platformClient, never()).bindGateway(anyString(), anyString(), anyString(), anyString());
    }

    @Test
    public void scanBindUnboundUserWithOrgBindsDirectly() {
        when(authClient.resolveMiniOpenid("code-1")).thenReturn(identity("openid-1"));
        when(platformClient.getGateway("GW0001")).thenReturn(gateway(null));
        when(authClient.findUserByOpenid("openid-1")).thenReturn(user("user-1", "000002"));

        Map<String, Object> result = service.scanBind("code-1", "GW0001");

        assertEquals("BOUND", result.get("result"));
        assertEquals("000002", result.get("orgCode"));
        assertEquals(false, result.get("provisioned"));
        verify(platformClient).bindGateway("GW0001", "000002", "WECHAT", "openid-1");
        verify(orgCodeAllocator, never()).allocate();
    }

    @Test
    public void scanBindUnboundUserWithoutOrgAttachesToNewOrg() {
        stubProducts();
        when(authClient.resolveMiniOpenid("code-1")).thenReturn(identity("openid-1"));
        when(platformClient.getGateway("GW0001")).thenReturn(gateway(null));
        when(authClient.findUserByOpenid("openid-1")).thenReturn(user("user-1", null));
        when(orgCodeAllocator.allocate()).thenReturn("000006");
        when(orgService.create(eq("000006"), anyString(), isNull(), isNull(), isNull())).thenReturn(org());

        Map<String, Object> result = service.scanBind("code-1", "GW0001");

        assertEquals("BOUND", result.get("result"));
        assertEquals("000006", result.get("orgCode"));
        assertEquals(true, result.get("provisioned"));
        InOrder inOrder = Mockito.inOrder(orgCodeAllocator, orgService, productService, roleService,
                authClient, platformClient);
        inOrder.verify(orgCodeAllocator).allocate();
        inOrder.verify(orgService).create(eq("000006"), anyString(), isNull(), isNull(), isNull());
        inOrder.verify(roleService).syncOrgAdminRole(eq("000006"), anyString(), any());
        inOrder.verify(authClient).updateUser(eq("user-1"), eq("wx_user"),
                eq(List.of("ORG_ADMIN_000006")), isNull());
        inOrder.verify(authClient).syncIdentity(eq("user-1"), eq("org-1"), eq("000006"));
        inOrder.verify(platformClient).bindGateway("GW0001", "000006", "WECHAT", "openid-1");
        // 无机构并入开通不建新用户
        verify(authClient, never()).createUser(anyString(), anyString(), anyList(), anyString(), anyString(),
                anyString(), anyString());
    }

    @Test
    public void scanBindUnboundNewUserProvisionsOrgAndBinds() {
        stubProducts();
        when(authClient.resolveMiniOpenid("code-1")).thenReturn(identity("openid12345678abcd"));
        when(platformClient.getGateway("GW0001")).thenReturn(gateway(null));
        when(authClient.findUserByOpenid("openid12345678abcd")).thenReturn(null);
        when(orgCodeAllocator.allocate()).thenReturn("000006");
        when(orgService.create(eq("000006"), anyString(), isNull(), isNull(), isNull())).thenReturn(org());
        when(authClient.createUser(anyString(), anyString(), anyList(), anyString(), anyString(),
                anyString(), anyString())).thenReturn(user("user-1", "000006"));

        Map<String, Object> result = service.scanBind("code-1", "GW0001");

        assertEquals("BOUND", result.get("result"));
        assertEquals("000006", result.get("orgCode"));
        assertEquals(true, result.get("provisioned"));
        verify(platformClient).bindGateway("GW0001", "000006", "WECHAT", "openid12345678abcd");
    }

    @Test
    public void scanBindConflictFallsBackToBoundSemantics() {
        when(authClient.resolveMiniOpenid("code-1")).thenReturn(identity("openid-1"));
        when(platformClient.getGateway("GW0001")).thenReturn(gateway(null)).thenReturn(gateway("000002"));
        when(authClient.findUserByOpenid("openid-1")).thenReturn(user("user-1", "000002"));
        when(platformClient.bindGateway(anyString(), anyString(), anyString(), anyString()))
                .thenThrow(AppException.conflict("gateway already bound"));

        Map<String, Object> result = service.scanBind("code-1", "GW0001");

        // 绑定期间被他人抢先 → 回读归属后按已绑定语义返回
        assertEquals("BOUND_SELF", result.get("result"));
        assertEquals("000002", result.get("orgCode"));
    }
}
