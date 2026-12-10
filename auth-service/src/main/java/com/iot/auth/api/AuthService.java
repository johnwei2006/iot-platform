package com.iot.auth.api;

import com.iot.api.auth.AuthDtos;
import com.iot.auth.audit.AuditService;
import com.iot.api.auth.AppException;
import com.iot.auth.config.AuthProperties;
import com.iot.auth.identity.User;
import com.iot.auth.identity.UserRepository;
import com.iot.auth.session.SessionRegistryService;
import com.iot.auth.token.TokenClaims;
import com.iot.auth.token.TokenService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** 认证业务：账号密码校验、令牌签发、刷新、登出、令牌校验、全局撤销、限流与审计。 */
@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    /** 用户版本/状态在 Redis 中的短缓存（verify 路径避免每次查库）。 */
    private static final long SESSION_STATE_CACHE_TTL_MS = 60_000L;

    private final UserRepository userRepository;
    private final TokenService tokenService;
    private final AuthProperties properties;
    private final StringRedisTemplate redis;
    private final LoginRateLimiter rateLimiter;
    private final AuditService auditService;
    private final SessionRegistryService sessionRegistry;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Autowired
    public AuthService(UserRepository userRepository, TokenService tokenService,
                       AuthProperties properties, StringRedisTemplate redis,
                       LoginRateLimiter rateLimiter, AuditService auditService,
                       SessionRegistryService sessionRegistry) {
        this.userRepository = userRepository;
        this.tokenService = tokenService;
        this.properties = properties;
        this.redis = redis;
        this.rateLimiter = rateLimiter;
        this.auditService = auditService;
        this.sessionRegistry = sessionRegistry;
    }

    public AuthDtos.TokenResponse login(AuthDtos.LoginRequest request, String ip) {
        AuthProperties.Client client = properties.findClient(request.getClientId());
        if (client == null) {
            log.warn("Login failed: reason=unknown-client clientId={} username={} ip={}",
                    request.getClientId(), request.getUsername(), ip);
            throw AppException.badRequest("unknown clientId: " + request.getClientId());
        }
        rateLimiter.check(request.getUsername(), ip);
        User user;
        try {
            user = userRepository.findByUsername(request.getUsername())
                    .orElseThrow(() -> AppException.unauthorized("invalid username or password"));
        } catch (AppException e) {
            log.warn("Login failed: reason=unknown-user username={} clientId={} ip={}",
                    request.getUsername(), request.getClientId(), ip);
            rateLimiter.recordFailure(request.getUsername(), ip);
            auditService.record(AuditService.LOGIN_FAILED, null, request.getUsername(),
                    request.getClientId(), ip, "unknown username");
            throw e;
        }
        if (!user.isEnabled()) {
            log.warn("Login failed: reason=user-disabled userId={} username={} clientId={} ip={}",
                    user.getId(), request.getUsername(), request.getClientId(), ip);
            rateLimiter.recordFailure(request.getUsername(), ip);
            auditService.record(AuditService.LOGIN_FAILED, user.getId(), request.getUsername(),
                    request.getClientId(), ip, "user disabled");
            throw AppException.forbidden("user disabled");
        }
        if (user.getPasswordHash() == null
                || !passwordEncoder.matches(request.getPassword(), user.getPasswordHash())) {
            log.warn("Login failed: reason=bad-password userId={} username={} clientId={} ip={}",
                    user.getId(), request.getUsername(), request.getClientId(), ip);
            rateLimiter.recordFailure(request.getUsername(), ip);
            auditService.record(AuditService.LOGIN_FAILED, user.getId(), request.getUsername(),
                    request.getClientId(), ip, "wrong password");
            throw AppException.unauthorized("invalid username or password");
        }
        rateLimiter.recordSuccess(request.getUsername(), ip);
        AuthDtos.TokenResponse response = issueTokens(user, request.getClientId(), request.getDeviceId(), ip);
        log.info("Login succeeded: userId={} username={} clientId={} ip={}",
                user.getId(), request.getUsername(), request.getClientId(), ip);
        auditService.record(AuditService.LOGIN_SUCCESS, user.getId(), request.getUsername(),
                request.getClientId(), ip, null);
        return response;
    }

    public AuthDtos.TokenResponse issueTokens(User user, String clientId, String deviceId) {
        return issueTokens(user, clientId, deviceId, null);
    }

    /** 签发令牌并登记会话；ip 用于强制退出列表展示登录来源。 */
    public AuthDtos.TokenResponse issueTokens(User user, String clientId, String deviceId, String ip) {
        Date now = new Date();
        user.setLastLoginAt(now);
        userRepository.updateLastLoginAt(user.getId(), now);

        String jti = UUID.randomUUID().toString();
        TokenClaims claims = new TokenClaims(user.getId(), clientId,
                new ArrayList<String>(user.getRoles()), jti, user.getTokenVersion(), deviceId,
                user.getOrgCode(), user.getDataScopes());
        String access = tokenService.issueAccessToken(claims);
        String refresh = tokenService.issueRefreshToken(user.getId(), clientId,
                deviceId, user.getTokenVersion());
        sessionRegistry.register(jti, user.getId(), user.getUsername(), user.getOrgCode(),
                clientId, deviceId, user.getTokenVersion(), ip, now,
                new Date(now.getTime() + properties.getAccessTtlMs()));

        AuthDtos.TokenResponse response = new AuthDtos.TokenResponse();
        response.setAccessToken(access);
        response.setRefreshToken(refresh);
        response.setExpiresInMs(properties.getAccessTtlMs());
        response.setUser(toUserInfo(user));
        return response;
    }

    /** SSO / 微信登录后按 userId 签发令牌；用户必须存在且启用。 */
    public AuthDtos.TokenResponse issueTokensById(String userId, String clientId, String deviceId) {
        return issueTokensById(userId, clientId, deviceId, null);
    }

    public AuthDtos.TokenResponse issueTokensById(String userId, String clientId, String deviceId, String ip) {
        AuthProperties.Client client = properties.findClient(clientId);
        if (client == null) {
            log.warn("Token issue failed: reason=unknown-client clientId={} userId={}", clientId, userId);
            throw AppException.badRequest("unknown clientId: " + clientId);
        }
        User user = userRepository.findById(userId).orElse(null);
        if (user == null) {
            log.warn("Token issue failed: reason=user-not-found userId={} clientId={}", userId, clientId);
            throw AppException.notFound("user not found");
        }
        if (!user.isEnabled()) {
            log.warn("Token issue failed: reason=user-disabled userId={} clientId={}", userId, clientId);
            throw AppException.forbidden("user disabled");
        }
        AuthDtos.TokenResponse tokens = issueTokens(user, clientId, deviceId, ip);
        log.info("Tokens issued by id: userId={} clientId={}", userId, clientId);
        return tokens;
    }

    /** 通过 openid 查找用户；不存在时返回 null，由调用方决定是否创建。 */
    public User findByOpenid(String openid) {
        return userRepository.findByOpenid(openid).orElse(null);
    }

    /** 创建微信用户（openid 首次登录）。 */
    public User createWechatUser(String openid, String unionid) {
        User user = new User();
        user.setOpenid(openid);
        user.setUnionid(unionid);
        user.setRoles(new ArrayList<String>(java.util.Collections.singletonList("TERMINAL")));
        return userRepository.save(user);
    }

    /** 绑定手机号到已有用户。 */
    public void bindPhone(String userId, String phone) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> AppException.notFound("user not found"));
        user.setPhone(phone);
        userRepository.save(user);
    }

    /**
     * 刷新令牌：refresh 轮换（旧 token 作废、签发新 token）。
     * 检测到已轮换 token 被重用时，立即撤销该用户全部会话并拒绝。
     */
    public AuthDtos.TokenResponse refresh(AuthDtos.RefreshRequest request, String cookieRefresh, String ip) {
        String refreshToken = firstNonBlank(request == null ? null : request.getRefreshToken(), cookieRefresh);
        if (refreshToken == null) {
            throw AppException.unauthorized("missing refresh token");
        }
        TokenService.RefreshData data;
        try {
            data = tokenService.rotateRefresh(refreshToken);
        } catch (TokenService.RefreshReuseException e) {
            log.warn("Refresh token reuse detected: userId={}; all sessions revoked", e.getUserId());
            revokeAllSessions(e.getUserId(), null);
            auditService.record(AuditService.REFRESH_REUSE, e.getUserId(), null, null, null,
                    "rotated refresh token reuse detected; all sessions revoked");
            throw AppException.unauthorized("refresh token reuse detected; all sessions revoked");
        }
        User user = userRepository.findById(data.getUserId())
                .orElseThrow(() -> AppException.unauthorized("invalid refresh token"));
        if (!user.isEnabled()) {
            throw AppException.forbidden("user disabled");
        }
        if (user.getTokenVersion() != data.getVersion()) {
            throw AppException.unauthorized("refresh token revoked");
        }
        String jti = UUID.randomUUID().toString();
        Date now = new Date();
        AuthDtos.TokenResponse response = new AuthDtos.TokenResponse();
        response.setAccessToken(tokenService.issueAccessFromRefresh(
                data, new ArrayList<String>(user.getRoles()),
                user.getOrgCode(), user.getDataScopes(), jti));
        sessionRegistry.register(jti, user.getId(), user.getUsername(), user.getOrgCode(),
                data.getClientId(), data.getDeviceId(), user.getTokenVersion(), ip, now,
                new Date(now.getTime() + properties.getAccessTtlMs()));
        response.setRefreshToken(tokenService.issueRefreshToken(user.getId(),
                data.getClientId(), data.getDeviceId(), user.getTokenVersion()));
        response.setExpiresInMs(properties.getAccessTtlMs());
        log.info("Token refreshed: userId={} clientId={}", user.getId(), data.getClientId());
        return response;
    }

    /** 登出单个会话：撤销 refresh、拉黑 access。 */
    public void logout(AuthDtos.LogoutRequest request, String ip) {
        boolean hasRefresh = request.getRefreshToken() != null;
        boolean hasAccess = request.getAccessToken() != null;
        tokenService.revoke(request.getRefreshToken(), request.getAccessToken());
        if (hasAccess) {
            try {
                String jti = tokenService.parseAccessToken(request.getAccessToken()).getId();
                if (jti != null) {
                    sessionRegistry.revoke(jti, "LOGOUT");
                }
            } catch (RuntimeException ignored) {
                // 无效 token 无需更新注册表
            }
        }
        if (hasRefresh || hasAccess) {
            auditService.record(AuditService.LOGOUT, null, null, null, ip, null);
        }
        log.info("Logout: hasRefresh={} hasAccess={} ip={}", hasRefresh, hasAccess, ip);
    }

    /**
     * 撤销该用户全部会话：递增 tokenVersion，使所有历史 access/refresh 立即失效。
     * 用于改密、禁用、管理员踢人与 refresh 重用响应。
     */
    public void revokeAllSessions(String userId, String ip) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> AppException.notFound("user not found"));
        user.setTokenVersion(user.getTokenVersion() + 1L);
        userRepository.save(user);
        sessionRegistry.revokeAll(userId, "REVOKE_ALL");
        redis.delete(sessionStateKey(userId));
        log.info("All sessions revoked: userId={} ip={}", userId, ip);
        auditService.record(AuditService.REVOKE_ALL, userId, user.getUsername(), null, ip,
                "tokenVersion bumped to " + user.getTokenVersion());
    }

    /** 校验 access token：签名/过期/黑名单之外，再核对用户状态与 tokenVersion。 */
    public AuthDtos.VerifyResponse verify(String accessToken) {
        TokenClaims claims = tokenService.verifyAccessToken(accessToken);
        SessionState state = loadSessionState(claims.getSubject());
        if (!state.enabled) {
            throw AppException.unauthorized("user disabled");
        }
        if (state.tokenVersion != claims.getTokenVersion()) {
            throw AppException.unauthorized("token revoked");
        }
        SessionRegistryService.SessionState sessionState =
                sessionRegistry.isActive(claims.getJti(), claims.getSubject(), claims.getTokenVersion());
        if (sessionState == SessionRegistryService.SessionState.REVOKED
                || sessionState == SessionRegistryService.SessionState.MISMATCH
                || (sessionState == SessionRegistryService.SessionState.MISSING
                    && properties.isSessionRegistryEnforce())) {
            throw AppException.unauthorized("token revoked");
        }
        AuthDtos.VerifyResponse response = new AuthDtos.VerifyResponse();
        response.setSubject(claims.getSubject());
        response.setClientId(claims.getClientId());
        response.setRoles(claims.getRoles());
        response.setTokenVersion(claims.getTokenVersion());
        response.setJti(claims.getJti());
        response.setOrg(claims.getOrgCode());
        response.setDataScopes(claims.getDataScopes());
        return response;
    }

    /** 用户版本/状态的 Redis 短缓存（"version|status"），revokeAllSessions 时主动失效。 */
    private SessionState loadSessionState(String userId) {
        String cached = redis.opsForValue().get(sessionStateKey(userId));
        if (cached != null) {
            String[] parts = cached.split("\\|", -1);
            if (parts.length == 2) {
                return new SessionState(Long.parseLong(parts[0]), "ENABLED".equals(parts[1]));
            }
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> AppException.unauthorized("user not found"));
        redis.opsForValue().set(sessionStateKey(userId),
                user.getTokenVersion() + "|" + user.getStatus(),
                SESSION_STATE_CACHE_TTL_MS, TimeUnit.MILLISECONDS);
        return new SessionState(user.getTokenVersion(), user.isEnabled());
    }

    private String sessionStateKey(String userId) {
        return properties.getRedisPrefix() + "userver:" + userId;
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.trim().isEmpty()) {
            return a.trim();
        }
        if (b != null && !b.trim().isEmpty()) {
            return b.trim();
        }
        return null;
    }

    /** 用户会话状态快照。 */
    private static class SessionState {
        private final long tokenVersion;
        private final boolean enabled;

        SessionState(long tokenVersion, boolean enabled) {
            this.tokenVersion = tokenVersion;
            this.enabled = enabled;
        }
    }

    private AuthDtos.UserInfo toUserInfo(User user) {
        AuthDtos.UserInfo info = new AuthDtos.UserInfo();
        info.setId(user.getId());
        info.setUsername(user.getUsername());
        info.setRoles(new ArrayList<String>(user.getRoles()));
        info.setOrgCode(user.getOrgCode());
        return info;
    }

    public UserRepository getUserRepository() {
        return userRepository;
    }

    public BCryptPasswordEncoder getPasswordEncoder() {
        return passwordEncoder;
    }
}
