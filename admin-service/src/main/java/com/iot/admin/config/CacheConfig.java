package com.iot.admin.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/** 菜单/产品等低变化数据短 TTL 本地缓存；不缓存用户凭证与权限判定结果。 */
@Configuration
@EnableCaching
public class CacheConfig {

    @Bean
    @Primary
    public CacheManager cacheManager() {
        CaffeineCacheManager manager = new CaffeineCacheManager("menu", "product");
        manager.setCaffeine(Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofSeconds(30))
                .maximumSize(500));
        return manager;
    }

    /** IP 归属地变化极少、免费接口限流：单独 24h TTL 缓存。 */
    @Bean
    public CaffeineCacheManager ipAddressCacheManager() {
        CaffeineCacheManager manager = new CaffeineCacheManager("ipAddress");
        manager.setCaffeine(Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofHours(24))
                .maximumSize(5000));
        return manager;
    }
}
