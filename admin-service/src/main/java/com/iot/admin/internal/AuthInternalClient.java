package com.iot.admin.internal;

import com.iot.admin.common.AppException;
import com.iot.api.auth.ApiResponse;
import com.iot.api.auth.AuthInternalFeignClient;
import com.iot.api.auth.UserSummary;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * auth-service 内部 API 封装（/internal/users/**，Feign + HMAC 签名）。
 * 保留原有公开方法签名与 UserSummary 类型，调用方无需改动。
 */
@Service
public class AuthInternalClient {

    private static final Logger log = LoggerFactory.getLogger(AuthInternalClient.class);

    private final AuthInternalFeignClient feignClient;

    @Autowired
    public AuthInternalClient(AuthInternalFeignClient feignClient) {
        this.feignClient = feignClient;
    }

    /** 用户摘要（兼容历史静态内部类引用；字段与共享契约一致）。 */
    public static class UserSummary {
        private String id;
        private String username;
        private List<String> roles;
        private String status;
        private long tokenVersion;
        private String orgId;
        private String orgCode;
        private String createBy;
        private String createSource;

        public String getId() { return id; }
        public void setId(String id) { this.id = id; }
        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }
        public List<String> getRoles() { return roles; }
        public void setRoles(List<String> roles) { this.roles = roles; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
        public long getTokenVersion() { return tokenVersion; }
        public void setTokenVersion(long tokenVersion) { this.tokenVersion = tokenVersion; }
        public String getOrgId() { return orgId; }
        public void setOrgId(String orgId) { this.orgId = orgId; }
        public String getOrgCode() { return orgCode; }
        public void setOrgCode(String orgCode) { this.orgCode = orgCode; }
        public String getCreateBy() { return createBy; }
        public void setCreateBy(String createBy) { this.createBy = createBy; }
        public String getCreateSource() { return createSource; }
        public void setCreateSource(String createSource) { this.createSource = createSource; }
    }

    public List<UserSummary> listUsers() {
        List<UserSummary> result = new ArrayList<UserSummary>();
        for (com.iot.api.auth.UserSummary shared : unwrap(feignClient.listUsers(), "list users")) {
            result.add(toLegacy(shared));
        }
        return result;
    }

    public UserSummary createUser(String username, String password, List<String> roles) {
        return createUser(username, password, roles, null, null);
    }

    /** 创建用户（可携带微信身份，供扫码开通自动建号）。 */
    public UserSummary createUser(String username, String password, List<String> roles, String openid, String unionid) {
        return createUser(username, password, roles, openid, unionid, null, null);
    }

    /** 创建用户并携带来源信息（create_by / create_source）。 */
    public UserSummary createUserWithSource(String username, String password, List<String> roles,
                                            String createBy, String createSource) {
        return createUser(username, password, roles, null, null, createBy, createSource);
    }

    /** 创建用户：同时支持微信身份与来源信息，供 admin-service 各创建路径统一写入。 */
    public UserSummary createUser(String username, String password, List<String> roles,
                                  String openid, String unionid, String createBy, String createSource) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("username", username);
        body.put("password", password);
        body.put("roles", roles == null ? new ArrayList<String>() : roles);
        if (openid != null && !openid.isEmpty()) {
            body.put("openid", openid);
            body.put("unionid", unionid);
        }
        if (createBy != null && !createBy.isEmpty()) {
            body.put("createBy", createBy);
        }
        if (createSource != null && !createSource.isEmpty()) {
            body.put("createSource", createSource);
        }
        return toLegacy(unwrap(feignClient.createUser(body), "create user"));
    }

    /** 物理删除用户（auth-service 同时撤销会话）。 */
    public void deleteUser(String id) {
        unwrap(feignClient.deleteUser(id), "delete user " + id);
    }

    /** 按 openid 查用户；不存在返回 null。 */
    public UserSummary findUserByOpenid(String openid) {
        return toLegacy(unwrap(feignClient.findUserByOpenid(openid), "find user by openid"));
    }

    /** 开放平台网站应用授权 code 换 openid/unionid（AppSecret 在 auth-service）。 */
    public com.iot.api.auth.WechatOpenIdentity resolveWechatOpenid(String code) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("code", code);
        return unwrap(feignClient.resolveWechatOpenid(body), "resolve wechat openid");
    }

    /** 小程序 wx.login code 换 openid/unionid（网关扫码绑定编排，AppSecret 在 auth-service）。 */
    public com.iot.api.auth.WechatOpenIdentity resolveMiniOpenid(String code) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("code", code);
        return unwrap(feignClient.resolveMiniOpenid(body), "resolve mini openid");
    }

    public UserSummary updateUser(String id, String username, List<String> roles, String status) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("username", username);
        body.put("roles", roles);
        body.put("status", status);
        return toLegacy(unwrap(feignClient.updateUser(id, body), "update user"));
    }

    public UserSummary resetPassword(String id, String password) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("password", password);
        return toLegacy(unwrap(feignClient.resetPassword(id, body), "reset password"));
    }

    public UserSummary syncIdentity(String id, String orgId, String orgCode) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("orgId", orgId);
        body.put("orgCode", orgCode);
        return toLegacy(unwrap(feignClient.syncIdentity(id, body), "sync identity"));
    }

    /** 强制退出：递增目标用户 tokenVersion，废除该账号全部 JWT。 */
    public void revoke(String userId) {
        unwrap(feignClient.revoke(userId), "revoke user " + userId);
    }

    /** 单会话强制退出：只撤销指定 jti。 */
    public void revokeSession(String jti) {
        unwrap(feignClient.revokeSession(jti), "revoke session " + jti);
    }

    /** 导航埋点：更新会话最近操作时间。 */
    public void touchSession(String jti) {
        unwrap(feignClient.touchSession(jti), "touch session " + jti);
    }

    /** 机构删除守护：检查该机构（含子机构前缀）下是否仍有用户。 */
    public boolean hasUsersUnderOrg(String orgCode) {
        for (UserSummary user : listUsers()) {
            String userOrg = user.getOrgCode();
            if (userOrg != null && (userOrg.equals(orgCode) || userOrg.startsWith(orgCode))) {
                return true;
            }
        }
        return false;
    }

    private <T> T unwrap(ApiResponse<T> response, String action) {
        if (response == null || response.getCode() != 200) {
            String message = response == null ? "empty response" : response.getMessage();
            log.error("Internal call to auth-service failed: {} - {}", action, message);
            throw AppException.badRequest("auth service call failed: " + action + " - " + message);
        }
        return response.getData();
    }

    private static UserSummary toLegacy(com.iot.api.auth.UserSummary shared) {
        if (shared == null) return null;
        UserSummary u = new UserSummary();
        u.setId(shared.getId());
        u.setUsername(shared.getUsername());
        u.setRoles(shared.getRoles());
        u.setStatus(shared.getStatus());
        u.setTokenVersion(shared.getTokenVersion());
        u.setOrgId(shared.getOrgId());
        u.setOrgCode(shared.getOrgCode());
        u.setCreateBy(shared.getCreateBy());
        u.setCreateSource(shared.getCreateSource());
        return u;
    }
}
