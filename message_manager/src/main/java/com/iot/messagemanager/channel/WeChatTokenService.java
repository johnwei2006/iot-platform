package com.iot.messagemanager.channel;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 微信公众号/小程序 access_token 缓存，按 appId 隔离，提前 200 秒过期。 */
@Component
public class WeChatTokenService {

    private static final String TOKEN_URL = "https://api.weixin.qq.com/cgi-bin/token?grant_type=client_credential&appid=%s&secret=%s";

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final Map<String, Token> cache = new ConcurrentHashMap<>();

    public WeChatTokenService(ObjectMapper objectMapper, RestClient.Builder restClientBuilder) {
        this.objectMapper = objectMapper;
        this.restClient = restClientBuilder.build();
    }

    public String accessToken(String appId, String secret) {
        if (appId == null || appId.isBlank() || secret == null || secret.isBlank()) {
            throw new IllegalStateException("微信 appId/secret 未配置");
        }
        Token cached = cache.get(appId);
        if (cached != null && cached.expiresAt.isAfter(Instant.now())) {
            return cached.value;
        }
        String url = String.format(TOKEN_URL,
                URLEncoder.encode(appId, StandardCharsets.UTF_8),
                URLEncoder.encode(secret, StandardCharsets.UTF_8));
        String body = restClient.get().uri(url).retrieve().body(String.class);
        Map<?, ?> json;
        try {
            json = objectMapper.readValue(body, Map.class);
        } catch (Exception e) {
            throw new IllegalStateException("微信 access_token 响应解析失败", e);
        }
        Object errcode = json.get("errcode");
        if (errcode != null && !"0".equals(String.valueOf(errcode))) {
            throw new IllegalStateException("微信 access_token 获取失败: " + json.get("errmsg"));
        }
        String token = String.valueOf(json.get("access_token"));
        long expiresIn = json.get("expires_in") == null ? 7200 : Long.parseLong(String.valueOf(json.get("expires_in")));
        cache.put(appId, new Token(token, Instant.now().plusSeconds(Math.max(60, expiresIn - 200))));
        return token;
    }

    private static class Token {
        private final String value;
        private final Instant expiresAt;

        private Token(String value, Instant expiresAt) {
            this.value = value;
            this.expiresAt = expiresAt;
        }
    }
}
