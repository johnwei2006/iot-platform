package com.iot.admin.access;

import com.iot.admin.common.IpUtil;
import com.iot.admin.common.RestTemplates;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.Map;

/** IP 归属地查询：ip-api.com 免费接口 + 24h 本地缓存；失败降级为空串，不影响访问记录写入。 */
@Component
public class IpAddressResolver {

    private static final Logger log = LoggerFactory.getLogger(IpAddressResolver.class);
    private final RestTemplate restTemplate;

    @Autowired
    public IpAddressResolver(RestTemplateBuilder builder) {
        this.restTemplate = RestTemplates.build(builder, 3000, 4000);
    }

    @Cacheable(cacheNames = "ipAddress", cacheManager = "ipAddressCacheManager", key = "#ip",
            unless = "#result == null || #result.isEmpty()")
    public String resolve(String ip) {
        if (!IpUtil.isGlobal(ip)) {
            return "";
        }
        try {
            URI uri = UriComponentsBuilder
                    .fromHttpUrl("http://ip-api.com/json/{ip}?lang=zh-CN&fields=status,country,regionName,city")
                    .buildAndExpand(ip).encode().toUri();
            Map<?, ?> body = restTemplate.getForObject(uri, Map.class);
            if (body == null || !"success".equals(String.valueOf(body.get("status")))) {
                return "";
            }
            String country = text(body.get("country"));
            String region = text(body.get("regionName"));
            String city = text(body.get("city"));
            if (city.isEmpty()) {
                return country + region;
            }
            return country + region + "-" + city;
        } catch (Exception e) {
            log.warn("IP address lookup failed for {}: {}", ip, e.getMessage());
            return "";
        }
    }

    private String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
