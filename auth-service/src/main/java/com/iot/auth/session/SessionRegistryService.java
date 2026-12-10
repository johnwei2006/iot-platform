package com.iot.auth.session;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.auth.config.AuthProperties;
import com.iot.auth.mapper.UserTokenSessionMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** 有效 JWT 会话注册表：MySQL 为准，Redis 镜像供各服务快速校验。 */
@Service
public class SessionRegistryService {

    public enum SessionState { ACTIVE, REVOKED, MISSING, MISMATCH }

    private static final long CLEANUP_RETENTION_MS = 7L * 24 * 60 * 60 * 1000;

    private final UserTokenSessionMapper mapper;
    private final StringRedisTemplate redis;
    private final AuthProperties properties;

    @Autowired
    public SessionRegistryService(UserTokenSessionMapper mapper, StringRedisTemplate redis,
                                  AuthProperties properties) {
        this.mapper = mapper;
        this.redis = redis;
        this.properties = properties;
    }

    /** 签发 access token 后登记会话；写入失败会让该 token 在权威模式下不可用。 */
    public void register(String jti, String userId, String username, String orgCode,
                         String clientId, String deviceId, long tokenVersion,
                         String ip, Date issuedAt, Date expiresAt) {
        UserTokenSession row = new UserTokenSession();
        row.setId(jti);
        row.setUserId(userId);
        row.setUsername(username);
        row.setOrgCode(orgCode);
        row.setClientId(clientId);
        row.setDeviceId(deviceId);
        row.setTokenVersion(tokenVersion);
        row.setUserIp(ip);
        row.setIssuedAt(issuedAt);
        row.setExpiresAt(expiresAt);
        row.setLastSeenAt(issuedAt);
        row.setStatus(UserTokenSession.STATUS_ACTIVE);
        mapper.insert(row);
        writeMirror(jti, userId, tokenVersion, expiresAt);
    }

    /** 校验镜像状态：键缺失返回 MISSING，由调用方按灰度开关决定是否放行。 */
    public SessionState isActive(String jti, String userId, long tokenVersion) {
        if (jti == null || jti.isEmpty()) {
            return SessionState.MISSING;
        }
        String value = redis.opsForValue().get(mirrorKey(jti));
        if (value == null) {
            return SessionState.MISSING;
        }
        String[] parts = value.split("\\|", -1);
        if (parts.length != 3 || !UserTokenSession.STATUS_ACTIVE.equals(parts[2])
                || userId == null || !userId.equals(parts[0])) {
            return SessionState.MISMATCH;
        }
        try {
            return Long.parseLong(parts[1]) == tokenVersion ? SessionState.ACTIVE : SessionState.MISMATCH;
        } catch (NumberFormatException e) {
            return SessionState.MISMATCH;
        }
    }

    public void touch(String jti) {
        if (jti == null || jti.isEmpty()) {
            return;
        }
        mapper.touch(jti, new Date());
    }

    /** 单会话撤销：标记 DB、删除镜像并把 jti 加入黑名单直到过期。 */
    public void revoke(String jti, String reason) {
        if (jti == null || jti.isEmpty()) {
            return;
        }
        UserTokenSession row = mapper.selectById(jti);
        mapper.revoke(jti, reason, new Date());
        redis.delete(mirrorKey(jti));
        if (row != null && row.getExpiresAt() != null) {
            long remaining = row.getExpiresAt().getTime() - System.currentTimeMillis();
            if (remaining > 0) {
                redis.opsForValue().set(properties.getRedisPrefix() + "blacklist:" + jti,
                        "1", remaining, TimeUnit.MILLISECONDS);
            }
        }
    }

    /** 整账号撤销：保留 tokenVersion 递增，同时把注册表会话全部标记为已撤销。 */
    public void revokeAll(String userId, String reason) {
        List<UserTokenSession> rows = mapper.selectList(Wrappers.<UserTokenSession>lambdaQuery()
                .eq(UserTokenSession::getUserId, userId)
                .eq(UserTokenSession::getStatus, UserTokenSession.STATUS_ACTIVE));
        Date now = new Date();
        for (UserTokenSession row : rows) {
            redis.delete(mirrorKey(row.getId()));
            if (row.getExpiresAt() != null) {
                long remaining = row.getExpiresAt().getTime() - now.getTime();
                if (remaining > 0) {
                    redis.opsForValue().set(properties.getRedisPrefix() + "blacklist:" + row.getId(),
                            "1", remaining, TimeUnit.MILLISECONDS);
                }
            }
        }
        mapper.revokeAllByUser(userId, reason, now);
    }

    public int cleanupExpired() {
        return mapper.deleteExpired(new Date(System.currentTimeMillis() - CLEANUP_RETENTION_MS));
    }

    private void writeMirror(String jti, String userId, long tokenVersion, Date expiresAt) {
        long ttl = expiresAt == null ? 0 : expiresAt.getTime() - System.currentTimeMillis();
        if (ttl <= 0) {
            return;
        }
        redis.opsForValue().set(mirrorKey(jti),
                userId + "|" + tokenVersion + "|" + UserTokenSession.STATUS_ACTIVE,
                ttl, TimeUnit.MILLISECONDS);
    }

    private String mirrorKey(String jti) {
        return properties.getRedisPrefix() + "session:" + jti;
    }
}
