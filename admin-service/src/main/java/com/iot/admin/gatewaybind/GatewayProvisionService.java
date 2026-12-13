package com.iot.admin.gatewaybind;

import com.iot.admin.audit.AdminAuditLogger;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 微信扫码开通编排（H5 网关绑定确认 + 小程序扫码绑定）：
 * 1. auth 内部端点换 openid（code 微信一次性）；
 * 2. platform_java 查网关：不存在直接失败；已绑定时按扫码人机构比对返回（小程序路径）；
 * 3. openid 用户已有机构 → 仅绑网关；无机构用户 → 并入开通；新 openid → 自动开通
 *    （机构编码自动分配 + 建机构 + SYS/IOT 产品 + ORG_ADMIN 角色 + 建微信用户）；
 * 4. platform_java 绑定网关（记录绑定事件）。
 * 跨服务无分布式事务，失败可直接重试（角色 upsert 幂等、机构编码唯一、绑定条件更新幂等语义）。
 */
@Service
public class GatewayProvisionService {

    private static final Logger log = LoggerFactory.getLogger(GatewayProvisionService.class);
    /** 固定开通产品编码：系统管理 / 物联网 */
    private static final String PRODUCT_SYS = "SYS";
    private static final String PRODUCT_IOT = "IOT";

    private final AuthInternalClient authClient;
    private final PlatformInternalClient platformClient;
    private final OrgService orgService;
    private final OrgCodeAllocator orgCodeAllocator;
    private final ProductRepository productRepository;
    private final ProductService productService;
    private final RoleService roleService;
    private final GatewayBindTokenResolver tokenResolver;
    private final SecureRandom secureRandom = new SecureRandom();

    @Autowired
    public GatewayProvisionService(AuthInternalClient authClient,
                                   PlatformInternalClient platformClient,
                                   OrgService orgService,
                                   OrgCodeAllocator orgCodeAllocator,
                                   ProductRepository productRepository,
                                   ProductService productService,
                                   RoleService roleService,
                                   GatewayBindTokenResolver tokenResolver) {
        this.authClient = authClient;
        this.platformClient = platformClient;
        this.orgService = orgService;
        this.orgCodeAllocator = orgCodeAllocator;
        this.productRepository = productRepository;
        this.productService = productService;
        this.roleService = roleService;
        this.tokenResolver = tokenResolver;
    }

    /** 扫码绑定确认入口；返回机构编码与是否本次开通。 */
    public Map<String, Object> confirmBind(String wechatCode, String gatewayCode, String state) {
        if (wechatCode == null || wechatCode.trim().isEmpty()
                || gatewayCode == null || gatewayCode.trim().isEmpty()
                || state == null || state.trim().isEmpty()) {
            throw AppException.badRequest("code, gatewayCode and state are required");
        }
        String gatewayCodeResolved = tokenResolver.resolve(gatewayCode.trim());
        com.iot.api.auth.WechatOpenIdentity identity = authClient.resolveWechatOpenid(wechatCode.trim());
        GatewaySummary gateway = platformClient.getGateway(gatewayCodeResolved);
        if (gateway.getOrgCode() != null && !gateway.getOrgCode().isEmpty()) {
            throw AppException.conflict("该网关已被绑定");
        }
        AuthInternalClient.UserSummary user = authClient.findUserByOpenid(identity.getOpenid());
        boolean provisioned = false;
        String orgCode;
        if (user != null) {
            if (user.getOrgCode() == null || user.getOrgCode().isEmpty()) {
                throw AppException.badRequest(
                        "WECHAT_NO_ORG_USER: 该微信已关联系统账号但无机构归属，请联系管理员处理");
            }
            orgCode = user.getOrgCode();
        } else {
            orgCode = provision(identity);
            provisioned = true;
        }
        platformClient.bindGateway(gatewayCodeResolved, orgCode, "WECHAT", identity.getOpenid());
        log.info("gateway bind confirmed: gateway={} orgCode={} provisioned={} openid={}",
                gatewayCodeResolved, orgCode, provisioned, maskOpenid(identity.getOpenid()));
        AdminAuditLogger.success("wechat:" + maskOpenid(identity.getOpenid()), "gateway.confirmBind",
                gatewayCodeResolved, "orgCode=" + orgCode + ", provisioned=" + provisioned);
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("gatewayCode", gatewayCodeResolved);
        result.put("orgCode", orgCode);
        result.put("provisioned", provisioned);
        return result;
    }

    /**
     * 小程序扫码绑定统一入口（mini wx.login code，扫码直达小程序）：
     * 1. 网关已绑定 → 扫码人归属机构与网关一致返回 BOUND_SELF，否则 BOUND_OTHER（含未注册/无机构人）；
     * 2. 网关未绑定 + 已注册用户有机构 → 直接绑定到该机构（BOUND）；
     * 3. 网关未绑定 + 已注册用户无机构（一键登录的 TERMINAL 用户）→ 并入开通：建机构/产品/角色挂到既有账号；
     * 4. 网关未绑定 + 未注册 → 自动开通（{@link #provision}）。
     * 绑定为条件更新，并发被抢先时回读归属后按已绑定语义返回；跨服务失败可直接重试。
     */
    public Map<String, Object> scanBind(String wechatCode, String gatewayCode) {
        if (wechatCode == null || wechatCode.trim().isEmpty()
                || gatewayCode == null || gatewayCode.trim().isEmpty()) {
            throw AppException.badRequest("code and gatewayCode are required");
        }
        com.iot.api.auth.WechatOpenIdentity identity = authClient.resolveMiniOpenid(wechatCode.trim());
        String openid = identity.getOpenid();
        String code = tokenResolver.resolve(gatewayCode.trim());
        GatewaySummary gateway = platformClient.getGateway(code);
        if (gateway.getOrgCode() != null && !gateway.getOrgCode().isEmpty()) {
            return boundResult(code, gateway.getOrgCode(), false,
                    authClient.findUserByOpenid(openid), openid);
        }
        UserSummary user = authClient.findUserByOpenid(openid);
        String orgCode;
        boolean provisioned;
        if (user != null && user.getOrgCode() != null && !user.getOrgCode().isEmpty()) {
            orgCode = user.getOrgCode();
            provisioned = false;
        } else if (user == null) {
            orgCode = provision(identity);
            provisioned = true;
        } else {
            orgCode = attachExistingUser(user);
            provisioned = true;
        }
        try {
            platformClient.bindGateway(code, orgCode, "WECHAT", openid);
        } catch (AppException e) {
            // 并发兜底：绑定期间被他人抢先 → 回读归属后按已绑定语义返回；非冲突原样抛出
            GatewaySummary latest = platformClient.getGateway(code);
            if (latest.getOrgCode() == null || latest.getOrgCode().isEmpty()) {
                throw e;
            }
            return boundResult(code, latest.getOrgCode(), provisioned,
                    authClient.findUserByOpenid(openid), openid);
        }
        log.info("gateway scan bind confirmed: gateway={} orgCode={} provisioned={} openid={}",
                code, orgCode, provisioned, maskOpenid(openid));
        AdminAuditLogger.success("wechat:" + maskOpenid(openid), "gateway.scanBind", code,
                "result=BOUND, orgCode=" + orgCode + ", provisioned=" + provisioned);
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("result", "BOUND");
        result.put("gatewayCode", code);
        result.put("orgCode", orgCode);
        result.put("provisioned", provisioned);
        return result;
    }

    /** 已绑定网关的扫码结果：扫码人归属机构与网关一致 → BOUND_SELF，否则 BOUND_OTHER。 */
    private Map<String, Object> boundResult(String gatewayCode, String gatewayOrgCode,
                                            boolean provisioned, UserSummary user, String openid) {
        boolean sameOrg = user != null && user.getOrgCode() != null
                && user.getOrgCode().equals(gatewayOrgCode);
        String resultCode = sameOrg ? "BOUND_SELF" : "BOUND_OTHER";
        AdminAuditLogger.success("wechat:" + maskOpenid(openid), "gateway.scanBind", gatewayCode,
                "result=" + resultCode + ", provisioned=" + provisioned);
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("result", resultCode);
        result.put("gatewayCode", gatewayCode);
        result.put("orgCode", sameOrg ? gatewayOrgCode : null);
        result.put("provisioned", provisioned);
        return result;
    }

    /**
     * 无机构已注册用户并入开通：建机构（编码自动分配）+ SYS/IOT 产品 + 机构管理员角色，
     * 保留原角色追加 ORG_ADMIN，同步机构归属。
     */
    private String attachExistingUser(UserSummary user) {
        String orgCode = orgCodeAllocator.allocate();
        Org org = orgService.create(orgCode, "微信机构-" + tail(user.getId(), 4), null, null, null);
        List<String> productIds = List.of(requireProductId(PRODUCT_SYS), requireProductId(PRODUCT_IOT));
        productService.assignOrgProducts(org.getId(), productIds);
        Role role = roleService.syncOrgAdminRole(org.getCode(), org.getName(),
                productService.allowedMenuIdsForOrg(org.getCode()));
        List<String> roles = new java.util.ArrayList<String>(
                user.getRoles() == null ? List.<String>of() : user.getRoles());
        if (!roles.contains(role.getCode())) {
            roles.add(role.getCode());
        }
        authClient.updateUser(user.getId(), user.getUsername(), roles, user.getStatus());
        authClient.syncIdentity(user.getId(), org.getId(), org.getCode());
        log.info("wechat org attached to existing user: orgCode={} userId={}", orgCode, user.getId());
        return orgCode;
    }

    /**
     * 自动开通：建机构（编码自动分配）→ 分配 SYS/IOT 产品（内部幂等同步机构管理员角色）
     * → 创建微信用户并授机构管理员角色 → 同步机构归属。
     */
    private String provision(com.iot.api.auth.WechatOpenIdentity identity) {
        String openid = identity.getOpenid();
        String orgCode = orgCodeAllocator.allocate();
        Org org = orgService.create(orgCode, "微信机构-" + tail(openid, 4), null, null, null);
        List<String> productIds = List.of(requireProductId(PRODUCT_SYS), requireProductId(PRODUCT_IOT));
        productService.assignOrgProducts(org.getId(), productIds);
        Role role = roleService.syncOrgAdminRole(org.getCode(), org.getName(),
                productService.allowedMenuIdsForOrg(org.getCode()));
        String username = "wx_" + openid.substring(0, Math.min(16, openid.length())) + "_" + tail(openid, 4);
        AuthInternalClient.UserSummary admin;
        try {
            admin = authClient.createUser(username, randomPassword(), List.of(role.getCode()),
                    openid, identity.getUnionid(), "wechat:" + maskOpenid(openid), "WECHAT");
        } catch (AppException e) {
            // 跨服务无事务：重试时账号可能已建好（username 冲突），复用既有账号继续
            admin = reuseExistingUser(username, openid);
        }
        authClient.syncIdentity(admin.getId(), org.getId(), org.getCode());
        log.info("wechat org provisioned: orgCode={} orgId={} role={} username={}",
                orgCode, org.getId(), role.getCode(), admin.getUsername());
        return orgCode;
    }

    private String requireProductId(String code) {
        Product product = productRepository.findByCode(code)
                .orElseThrow(() -> AppException.badRequest("product not initialized: " + code));
        return product.getId();
    }

    private AuthInternalClient.UserSummary reuseExistingUser(String username, String openid) {
        for (AuthInternalClient.UserSummary candidate : authClient.listUsers()) {
            if (username.equals(candidate.getUsername())) {
                return candidate;
            }
        }
        throw AppException.badRequest("auth service create user failed and no existing user found: " + username);
    }

    private String randomPassword() {
        String alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789";
        StringBuilder sb = new StringBuilder(16);
        for (int i = 0; i < 16; i++) {
            sb.append(alphabet.charAt(secureRandom.nextInt(alphabet.length())));
        }
        return sb.toString();
    }

    private String tail(String value, int length) {
        if (value == null || value.isEmpty()) {
            return "0000";
        }
        return value.length() <= length ? value : value.substring(value.length() - length);
    }

    private String maskOpenid(String openid) {
        if (openid == null || openid.length() <= 8) {
            return "***";
        }
        return openid.substring(0, 4) + "***" + openid.substring(openid.length() - 4);
    }
}
