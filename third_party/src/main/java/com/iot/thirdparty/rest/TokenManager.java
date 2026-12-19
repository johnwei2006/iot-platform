package com.iot.thirdparty.rest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.thirdparty.crypto.CryptoService;
import com.iot.thirdparty.model.ThirdEndpoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 厂商 token 生命周期管理（及时雨 Bearer / 慧尔 X-Access-Token + X-Tenant-Id）。
 *
 * <p>auth_type=PASSWORD_LOGIN 时，用解密后的 username/password 调 login_path 获取 token；
 * 响应 token 可能在 result.token（慧尔）或根 token（及时雨）。过期时间取响应 exp/expireTime，
 * 无则按 TTL 兜底（默认 2 小时）。401 由 {@link VendorRestClient} 触发 invalidate 后重新登录重试。</p>
 */
@Component
public class TokenManager {

    private static final Logger log = LoggerFactory.getLogger(TokenManager.class);
    private static final long DEFAULT_TTL_MS = 2 * 60 * 60 * 1000L;

    private final RestTemplate restTemplate;
    private final CryptoService cryptoService;
    private final ObjectMapper mapper = new ObjectMapper();
    private final Map<String, CachedToken> tokens = new ConcurrentHashMap<>();

    public TokenManager(RestTemplate restTemplate, CryptoService cryptoService) {
        this.restTemplate = restTemplate;
        this.cryptoService = cryptoService;
    }

    /** 获取有效 token（不存在/过期时登录）。 */
    public String getToken(ThirdEndpoint endpoint) {
        if (endpoint == null || !"PASSWORD_LOGIN".equalsIgnoreCase(endpoint.getAuthType())) {
            return null;
        }
        CachedToken cached = tokens.get(endpoint.getId());
        if (cached != null && cached.valid()) {
            return cached.token;
        }
        synchronized (this) {
            cached = tokens.get(endpoint.getId());
            if (cached != null && cached.valid()) {
                return cached.token;
            }
            LoginResult result = login(endpoint);
            tokens.put(endpoint.getId(), new CachedToken(result.token, result.expiresAt));
            return result.token;
        }
    }

    /** 401 时调用：强制下次重新登录。 */
    public void invalidate(String endpointId) {
        tokens.remove(endpointId);
    }

    private LoginResult login(ThirdEndpoint endpoint) {
        if (endpoint.getLoginPath() == null || endpoint.getLoginPath().isEmpty()) {
            throw new IllegalStateException("login_path is required for PASSWORD_LOGIN: " + endpoint.getVendorCode());
        }
        String url = endpoint.getRestBaseUrl() + endpoint.getLoginPath();
        String username = cryptoService.decrypt(endpoint.getUsernameEnc());
        String password = cryptoService.decrypt(endpoint.getPasswordEnc());
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        if ("HUIER".equalsIgnoreCase(endpoint.getVendorCode())) {
            body.put("username", username);
            body.put("password", password);
            body.put("systemType", "02");
        } else {
            body.put("loginName", username);
            body.put("password", password);
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        try {
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST,
                    new HttpEntity<>(mapper.writeValueAsString(body), headers), String.class);
            JsonNode json = mapper.readTree(response.getBody());
            String token = extractToken(json);
            if (token == null || token.isEmpty()) {
                throw new IllegalStateException("login response has no token: " + endpoint.getVendorCode());
            }
            log.info("vendor token obtained: vendor={} endpoint={}", endpoint.getVendorCode(), endpoint.getId());
            return new LoginResult(token, expiresAt(json));
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("vendor login failed: vendor=" + endpoint.getVendorCode()
                    + " reason=" + e.getMessage(), e);
        }
    }

    /** 兼容根 token / result.token / data.token / accessToken 等常见结构。 */
    static String extractToken(JsonNode json) {
        if (json == null) {
            return null;
        }
        String[] fields = {"token", "access_token", "accessToken", "result.token",
                "result.accessToken", "data.token", "data.accessToken"};
        for (String field : fields) {
            String token = textAt(json, field);
            if (!token.isEmpty()) {
                return token;
            }
        }
        return null;
    }

    private static String textAt(JsonNode json, String path) {
        JsonNode node = json;
        for (String part : path.split("\\.")) {
            node = node == null ? null : node.get(part);
        }
        return node == null || node.isNull() ? "" : node.asText().trim();
    }

    /** exp/expireTime 按秒或毫秒识别；expiresIn 按秒识别；无有效期则 2 小时兜底。 */
    private static long expiresAt(JsonNode json) {
        long now = System.currentTimeMillis();
        Long absolute = firstLong(json, "exp", "expireTime", "result.exp", "result.expireTime",
                "data.exp", "data.expireTime");
        if (absolute != null && absolute > 0) {
            long ms = absolute < 1_000_000_000_000L ? absolute * 1000L : absolute;
            if (ms > now) {
                return ms;
            }
        }
        Long relative = firstLong(json, "expiresIn", "expireIn", "result.expiresIn", "data.expiresIn");
        if (relative != null && relative > 0) {
            long ttl = relative < 1_000_000L ? relative * 1000L : relative;
            return now + Math.max(60_000L, ttl);
        }
        return now + DEFAULT_TTL_MS;
    }

    private static Long firstLong(JsonNode json, String... paths) {
        for (String path : paths) {
            JsonNode node = json;
            for (String part : path.split("\\.")) {
                node = node == null ? null : node.get(part);
            }
            if (node != null && node.isNumber()) {
                return node.longValue();
            }
        }
        return null;
    }

    private static class LoginResult {
        private final String token;
        private final long expiresAt;

        private LoginResult(String token, long expiresAt) {
            this.token = token;
            this.expiresAt = expiresAt;
        }
    }

    private static class CachedToken {
        private final String token;
        private final long expiresAt;

        CachedToken(String token, long expiresAt) {
            this.token = token;
            this.expiresAt = expiresAt;
        }

        boolean valid() {
            return token != null && !token.isEmpty() && System.currentTimeMillis() < expiresAt;
        }
    }
}
