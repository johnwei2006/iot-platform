package com.iot.platform.service.video;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

/**
 * 视频云平台数据的 Redis 缓存：访问令牌 + 设备在线状态。
 *
 * <p>Redis 不可用时全部降级为"直连云平台"，不抛异常影响列表接口。</p>
 */
@Component
public class VideoCloudCache {

    private static final Logger log = LoggerFactory.getLogger(VideoCloudCache.class);

    /** 在线状态缓存 TTL：5 分钟。 */
    public static final long STATUS_TTL_SECONDS = 300L;
    /** 令牌提前失效时间：5 分钟，避免边界失效。 */
    public static final long TOKEN_EXPIRE_SKEW_MS = 5L * 60L * 1000L;

    private static final String TOKEN_PREFIX = "video:token:";
    private static final String STATUS_PREFIX = "video:status:";

    private final StringRedisTemplate template;

    public VideoCloudCache(ObjectProvider<StringRedisTemplate> provider) {
        this.template = provider.getIfAvailable();
    }

    /** 读令牌。 */
    public String getToken(String firm, String appKey) {
        if (template == null) {
            return null;
        }
        try {
            String value = template.opsForValue().get(TOKEN_PREFIX + firm + ":" + appKey);
            return (value == null || value.isEmpty()) ? null : value;
        } catch (Exception e) {
            log.warn("读取视频令牌缓存失败，降级为直连云平台: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 写令牌。
     *
     * @param expireTime 云平台返回的过期时间（毫秒时间戳）
     */
    public void putToken(String firm, String appKey, String token, long expireTime) {
        if (template == null || token == null) {
            return;
        }
        long ttlMs = expireTime - System.currentTimeMillis() - TOKEN_EXPIRE_SKEW_MS;
        if (ttlMs <= 0L) {
            // 云平台给的剩余寿命过短（不足 5 分钟），不缓存，避免频繁失效
            return;
        }
        try {
            template.opsForValue().set(TOKEN_PREFIX + firm + ":" + appKey, token,
                    ttlMs, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            log.warn("写入视频令牌缓存失败（降级为每次直连）: {}", e.getMessage());
        }
    }

    /** 读在线状态缓存。 */
    public Integer getStatus(String deviceSerial) {
        if (template == null) {
            return null;
        }
        try {
            String value = template.opsForValue().get(STATUS_PREFIX + deviceSerial);
            if (value == null || value.isEmpty()) {
                return null;
            }
            return Integer.valueOf(value);
        } catch (Exception e) {
            log.warn("读取视频在线状态缓存失败: {}", e.getMessage());
            return null;
        }
    }

    /** 写在线状态缓存。 */
    public void putStatus(String deviceSerial, int status) {
        if (template == null || deviceSerial == null) {
            return;
        }
        try {
            template.opsForValue().set(STATUS_PREFIX + deviceSerial, String.valueOf(status),
                    STATUS_TTL_SECONDS, TimeUnit.SECONDS);
        } catch (Exception e) {
            log.warn("写入视频在线状态缓存失败: {}", e.getMessage());
        }
    }
}
