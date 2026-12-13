package com.iot.auth.internal;

import com.iot.auth.audit.AuditService;
import com.iot.api.auth.AppException;
import com.iot.auth.identity.User;
import com.iot.auth.identity.UserRepository;
import com.iot.auth.session.SessionRegistryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 内部用户管理（供 admin-service 经 HMAC 调用）：
 * 用户资料与机构/数据权限由 admin-service 作为权威源维护，
 * 本服务只负责凭证（BCrypt 密码）、tokenVersion 与最终落库。
 */
@Service
public class InternalUserService {

    private static final Logger log = LoggerFactory.getLogger(InternalUserService.class);

    private final UserRepository userRepository;
    private final StringRedisTemplate redis;
    private final AuditService auditService;
    private final SessionRegistryService sessionRegistry;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Autowired
    public InternalUserService(UserRepository userRepository, StringRedisTemplate redis,
                               AuditService auditService, SessionRegistryService sessionRegistry) {
        this.userRepository = userRepository;
        this.redis = redis;
        this.auditService = auditService;
        this.sessionRegistry = sessionRegistry;
    }

    /** 全量用户列表（供管理页查询；内部接口，暂不分页，上限 1000）。 */
    public List<UserSummary> list() {
        List<UserSummary> result = new ArrayList<UserSummary>();
        for (User user : userRepository.findAll()) {
            result.add(toSummary(user));
        }
        return result.size() > 1000 ? result.subList(0, 1000) : result;
    }

    /** 创建用户（分配凭证），角色与机构信息随后由 identity 接口同步。 */
    public UserSummary create(String username, String password, List<String> roles) {
        return create(username, password, roles, null, null, null, "UNKNOWN");
    }

    /** 创建用户（可携带微信身份：openid/unionid，供扫码开通自动建号）。 */
    public UserSummary create(String username, String password, List<String> roles, String openid, String unionid) {
        return create(username, password, roles, openid, unionid, null, "UNKNOWN");
    }

    /** 创建用户并写入来源信息（create_by / create_source）。 */
    public UserSummary create(String username, String password, List<String> roles,
                              String openid, String unionid, String createBy, String createSource) {
        if (userRepository.findByUsername(username).isPresent()) {
            throw AppException.conflict("username already exists: " + username);
        }
        if (openid != null && !openid.isEmpty() && userRepository.findByOpenid(openid).isPresent()) {
            throw AppException.conflict("openid already exists");
        }
        User user = new User();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setRoles(roles == null ? new ArrayList<String>() : new ArrayList<String>(roles));
        user.setStatus("ENABLED");
        user.setTokenVersion(0L);
        user.setCreatedAt(new java.util.Date());
        user.setCreateBy(createBy);
        user.setCreateSource(createSource);
        if (openid != null && !openid.isEmpty()) {
            user.setOpenid(openid);
            user.setUnionid(unionid);
        }
        User saved = userRepository.save(user);
        log.info("Internal user created: {} ({}) source={} createBy={}",
                username, saved.getId(), saved.getCreateSource(), saved.getCreateBy());
        return toSummary(saved);
    }

    /** 按 openid 查用户摘要；不存在返回 null（由调用方区分新用户）。 */
    public UserSummary findByOpenid(String openid) {
        if (openid == null || openid.isEmpty()) {
            return null;
        }
        return userRepository.findByOpenid(openid).map(this::toSummary).orElse(null);
    }

    /** 更新用户名/角色/状态。 */
    public UserSummary update(String id, String username, List<String> roles, String status) {
        User user = requireUser(id);
        boolean disabling = "DISABLED".equals(status) && user.isEnabled();
        if (username != null && !username.trim().isEmpty() && !username.equals(user.getUsername())) {
            if (userRepository.findByUsername(username.trim()).isPresent()) {
                throw AppException.conflict("username already exists: " + username);
            }
            user.setUsername(username.trim());
        }
        if (roles != null) {
            user.setRoles(new ArrayList<String>(roles));
        }
        if (status != null && ("ENABLED".equals(status) || "DISABLED".equals(status))) {
            if (disabling) {
                bumpTokenVersion(user);
            }
            user.setStatus(status);
        }
        User saved = userRepository.save(user);
        log.info("Internal user updated: id={} username={} status={} roles={} tokenVersionBumped={}",
                saved.getId(), saved.getUsername(), saved.getStatus(), saved.getRoles(), disabling);
        return toSummary(saved);
    }

    /** 物理删除用户：先撤销会话与状态缓存，再删除 sys_user 记录。 */
    public void delete(String id) {
        User user = requireUser(id);
        sessionRegistry.revokeAll(user.getId(), "USER_DELETED");
        redis.delete("auth:userver:" + user.getId());
        userRepository.deleteById(user.getId());
        log.info("Internal user deleted: id={} username={}", user.getId(), user.getUsername());
        auditService.record(AuditService.USER_DELETED, user.getId(), user.getUsername(), "admin_service",
                null, "user deleted via internal api");
    }

    /** 重置密码：更新 BCrypt 哈希并递增 tokenVersion 强制全部会话下线。 */
    public UserSummary resetPassword(String id, String password) {
        User user = requireUser(id);
        user.setPasswordHash(passwordEncoder.encode(password));
        bumpTokenVersion(user);
        User saved = userRepository.save(user);
        log.info("Internal user password reset: id={} username={} tokenVersion={}",
                saved.getId(), saved.getUsername(), saved.getTokenVersion());
        auditService.record(AuditService.REVOKE_ALL, user.getId(), user.getUsername(), "admin_service",
                null, "password reset via internal api");
        return toSummary(saved);
    }

    /** 同步机构归属（角色分配后由 admin-service 调用）。 */
    public UserSummary syncIdentity(String id, String orgId, String orgCode) {
        User user = requireUser(id);
        user.setOrgId(orgId);
        user.setOrgCode(orgCode);
        // 机构/权限变更需重新签发 token 才生效
        bumpTokenVersion(user);
        User saved = userRepository.save(user);
        log.info("Internal user identity synced: id={} username={} orgCode={} tokenVersion={}",
                saved.getId(), saved.getUsername(), saved.getOrgCode(), saved.getTokenVersion());
        return toSummary(saved);
    }

    private void bumpTokenVersion(User user) {
        user.setTokenVersion(user.getTokenVersion() + 1L);
        sessionRegistry.revokeAll(user.getId(), "USER_STATE_CHANGED");
        redis.delete("auth:userver:" + user.getId());
    }

    private User requireUser(String id) {
        return userRepository.findById(id)
                .orElseThrow(() -> AppException.notFound("user not found: " + id));
    }

    private UserSummary toSummary(User user) {
        UserSummary summary = new UserSummary();
        summary.setId(user.getId());
        summary.setUsername(user.getUsername());
        summary.setRoles(user.getRoles());
        summary.setStatus(user.getStatus());
        summary.setTokenVersion(user.getTokenVersion());
        summary.setOrgId(user.getOrgId());
        summary.setOrgCode(user.getOrgCode());
        summary.setCreateBy(user.getCreateBy());
        summary.setCreateSource(user.getCreateSource());
        return summary;
    }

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
}
