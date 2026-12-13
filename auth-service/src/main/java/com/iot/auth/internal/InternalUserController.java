package com.iot.auth.internal;

import com.iot.api.auth.ApiResponse;
import com.iot.auth.api.AuthService;
import com.iot.auth.common.IpUtil;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 内部用户管理 API（/internal/**，经 InternalAuthFilter HMAC 鉴权），
 * 仅供 admin-service 调用，不对外暴露。
 */
@RestController
@RequestMapping("/internal/users")
public class InternalUserController {

    private final InternalUserService userService;
    private final AuthService authService;

    @Autowired
    public InternalUserController(InternalUserService userService, AuthService authService) {
        this.userService = userService;
        this.authService = authService;
    }

    @GetMapping
    public ApiResponse<List<InternalUserService.UserSummary>> list() {
        return ApiResponse.success(userService.list());
    }

    @PostMapping
    public ApiResponse<InternalUserService.UserSummary> create(@RequestBody CreateUserRequest request) {
        return ApiResponse.success(userService.create(request.getUsername(),
                request.getPassword(), request.getRoles(), request.getOpenid(), request.getUnionid(),
                request.getCreateBy(), request.getCreateSource()));
    }

    /** 物理删除用户并撤销会话（由 admin-service 经内部 API 调用）。 */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable String id) {
        userService.delete(id);
        return ApiResponse.success(null);
    }

    /** 按 openid 查用户摘要（微信开通编排）；不存在返回 data=null。 */
    @GetMapping("/by-openid")
    public ApiResponse<InternalUserService.UserSummary> findByOpenid(@RequestParam("openid") String openid) {
        return ApiResponse.success(userService.findByOpenid(openid));
    }

    @PutMapping("/{id}")
    public ApiResponse<InternalUserService.UserSummary> update(@PathVariable String id,
                                                               @RequestBody UpdateUserRequest request) {
        return ApiResponse.success(userService.update(id, request.getUsername(),
                request.getRoles(), request.getStatus()));
    }

    /** 重置密码并递增 tokenVersion（全端强制下线）。 */
    @PostMapping("/{id}/password")
    public ApiResponse<InternalUserService.UserSummary> resetPassword(@PathVariable String id,
                                                                      @RequestBody Map<String, String> body) {
        return ApiResponse.success(userService.resetPassword(id, body.get("password")));
    }

    /** 强制退出：递增 tokenVersion，废除该账号所有 access/refresh（全设备）。 */
    @PostMapping("/{id}/revoke")
    public ApiResponse<Void> revoke(@PathVariable String id, HttpServletRequest request) {
        authService.revokeAllSessions(id, IpUtil.clientIp(request));
        return ApiResponse.success(null);
    }

    /** 同步机构归属（角色分配后由 admin-service 调用）。 */
    @PostMapping("/{id}/identity")
    public ApiResponse<InternalUserService.UserSummary> syncIdentity(@PathVariable String id,
                                                                     @RequestBody IdentityRequest request) {
        return ApiResponse.success(userService.syncIdentity(id, request.getOrgId(),
                request.getOrgCode()));
    }

    public static class CreateUserRequest {
        private String username;
        private String password;
        private List<String> roles;
        private String openid;
        private String unionid;
        private String createBy;
        private String createSource;
        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }
        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
        public List<String> getRoles() { return roles; }
        public void setRoles(List<String> roles) { this.roles = roles; }
        public String getOpenid() { return openid; }
        public void setOpenid(String openid) { this.openid = openid; }
        public String getUnionid() { return unionid; }
        public void setUnionid(String unionid) { this.unionid = unionid; }
        public String getCreateBy() { return createBy; }
        public void setCreateBy(String createBy) { this.createBy = createBy; }
        public String getCreateSource() { return createSource; }
        public void setCreateSource(String createSource) { this.createSource = createSource; }
    }

    public static class UpdateUserRequest {
        private String username;
        private List<String> roles;
        private String status;
        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }
        public List<String> getRoles() { return roles; }
        public void setRoles(List<String> roles) { this.roles = roles; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
    }

    public static class IdentityRequest {
        private String orgId;
        private String orgCode;
        public String getOrgId() { return orgId; }
        public void setOrgId(String orgId) { this.orgId = orgId; }
        public String getOrgCode() { return orgCode; }
        public void setOrgCode(String orgCode) { this.orgCode = orgCode; }
    }
}
