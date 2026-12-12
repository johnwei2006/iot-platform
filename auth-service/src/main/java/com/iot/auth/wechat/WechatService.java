package com.iot.auth.wechat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.api.auth.AuthDtos;
import com.iot.auth.api.AuthService;
import com.iot.api.auth.AppException;
import com.iot.auth.config.AuthProperties;
import com.iot.auth.identity.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.TimeUnit;

/**
 * 微信小程序登录：后端用 AppID + AppSecret 调微信 jscode2session，前端 never 持有 AppSecret。
 *
 * <p>手机号绑定使用微信新规的 getPhoneNumber code，调用 phonenumber/getuserphonenumber
 * 换取手机号。两个接口都必须服务端调用，token 不下发前端。
 */
@Service
public class WechatService {

    private static final Logger log = LoggerFactory.getLogger(WechatService.class);
    private static final String JSCODE2SESSION_URL =
            "https://api.weixin.qq.com/sns/jscode2session";
    private static final String GET_PHONE_URL =
            "https://api.weixin.qq.com/cgi-bin/phonenumber/getuserphonenumber";
    /** 开放平台网站应用：oauth2 code 换 openid */
    private static final String OPEN_OAUTH2_TOKEN_URL =
            "https://api.weixin.qq.com/sns/oauth2/access_token";
    private static final String QRCONNECT_URL = "https://open.weixin.qq.com/connect/qrconnect";
    /** 小程序码（getwxacodeunlimit）生成接口 */
    private static final String WXA_QRCODE_URL = "https://api.weixin.qq.com/wxa/getwxacodeunlimit";
    /** 登录 ticket 状态前缀：CONFIRMED:<userId> */
    private static final String QR_CONFIRMED_PREFIX = "CONFIRMED:";
    private static final String QR_PENDING = "PENDING";
    private static final String QR_NO_ORG = "NO_ORG";

    private final AuthProperties properties;
    private final AuthService authService;
    private final RestTemplate restTemplate;
    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final java.security.SecureRandom secureRandom = new java.security.SecureRandom();

    @Autowired
    public WechatService(AuthProperties properties, AuthService authService,
                         RestTemplate restTemplate, StringRedisTemplate redis) {
        this.properties = properties;
        this.authService = authService;
        this.restTemplate = restTemplate;
        this.redis = redis;
    }

    /** wx.login 的 code 换取本平台令牌；首次登录自动创建 TERMINAL 用户。 */
    public AuthDtos.TokenResponse login(String code, String clientId, String deviceId, String ip) {
        requireWechatConfig();
        JsonNode session = callJscode2Session(code);
        String openid = text(session, "openid");
        if (openid == null || openid.isEmpty()) {
            String errcode = text(session, "errcode");
            String errmsg = text(session, "errmsg");
            log.warn("wechat jscode2session failed: errcode={} errmsg={}", errcode, errmsg);
            throw AppException.unauthorized("wechat login failed: " + errmsg);
        }
        String unionid = text(session, "unionid");
        User user = authService.findByOpenid(openid);
        if (user == null) {
            user = authService.createWechatUser(openid, unionid);
        }
        return authService.issueTokensById(user.getId(),
                clientId == null ? "mini" : clientId, deviceId, ip);
    }

    /** getPhoneNumber 的 code 换取手机号并绑定当前用户。 */
    public void bindPhone(String userId, String phoneCode) {
        requireWechatConfig();
        String accessToken = fetchAccessToken();
        String url = UriComponentsBuilder.fromHttpUrl(GET_PHONE_URL)
                .queryParam("access_token", accessToken)
                .toUriString();
        String body = "{\"code\":\"" + escapeJson(phoneCode) + "\"}";
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
        ResponseEntity<String> response = restTemplate.postForEntity(url,
                new org.springframework.http.HttpEntity<String>(body, headers), String.class);
        JsonNode json;
        try {
            json = objectMapper.readTree(response.getBody());
        } catch (Exception e) {
            log.warn("Invalid wechat phone response: {}", e.getMessage());
            throw AppException.badRequest("invalid wechat phone response");
        }
        if (json.path("errcode").asInt(0) != 0) {
            log.warn("wechat phone bind failed: errcode={} errmsg={}",
                    json.path("errcode").asInt(0), json.path("errmsg").asText());
            throw AppException.badRequest("wechat phone bind failed: " + json.path("errmsg").asText());
        }
        String phone = json.path("phone_info").path("purePhoneNumber").asText(null);
        if (phone == null || phone.isEmpty()) {
            phone = json.path("phone_info").path("phoneNumber").asText(null);
        }
        if (phone == null || phone.isEmpty()) {
            log.warn("wechat phone bind failed: phone not returned");
            throw AppException.badRequest("wechat phone not returned");
        }
        authService.bindPhone(userId, phone);
    }

    private JsonNode callJscode2Session(String code) {
        String url = UriComponentsBuilder.fromHttpUrl(JSCODE2SESSION_URL)
                .queryParam("appid", properties.getWechat().getAppId())
                .queryParam("secret", properties.getWechat().getAppSecret())
                .queryParam("js_code", code)
                .queryParam("grant_type", "authorization_code")
                .toUriString();
        ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
        try {
            return objectMapper.readTree(response.getBody());
        } catch (Exception e) {
            throw AppException.badRequest("invalid wechat session response");
        }
    }

    private String fetchAccessToken() {
        // access_token 每日获取配额有限，Redis 缓存至过期前（留 200s 余量），bindPhone/小程序码生成共用
        String cacheKey = properties.getRedisPrefix() + "wxa:access_token";
        String cached = redis.opsForValue().get(cacheKey);
        if (cached != null && !cached.isEmpty()) {
            return cached;
        }
        String url = UriComponentsBuilder
                .fromHttpUrl("https://api.weixin.qq.com/cgi-bin/token")
                .queryParam("grant_type", "client_credential")
                .queryParam("appid", properties.getWechat().getAppId())
                .queryParam("secret", properties.getWechat().getAppSecret())
                .toUriString();
        ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
        try {
            JsonNode json = objectMapper.readTree(response.getBody());
            String token = text(json, "access_token");
            if (token == null || token.isEmpty()) {
                log.warn("wechat access_token unavailable: errcode={} errmsg={}",
                        text(json, "errcode"), text(json, "errmsg"));
                throw AppException.badRequest("wechat access_token unavailable");
            }
            long expiresIn = json.path("expires_in").asLong(7200);
            redis.opsForValue().set(cacheKey, token,
                    Math.max(60, expiresIn - 200), TimeUnit.SECONDS);
            return token;
        } catch (AppException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Invalid wechat token response: {}", e.getMessage());
            throw AppException.badRequest("invalid wechat token response");
        }
    }

    private void requireWechatConfig() {
        AuthProperties.Wechat wechat = properties.getWechat();
        if (wechat == null || wechat.getAppId() == null || wechat.getAppId().trim().isEmpty()
                || wechat.getAppSecret() == null || wechat.getAppSecret().trim().isEmpty()) {
            throw AppException.badRequest("wechat appId/appSecret not configured");
        }
    }

    // ===== 开放平台网站应用（web 扫码登录 / 网关绑定 H5 授权） =====

    private void requireOpenConfig() {
        AuthProperties.Wechat wechat = properties.getWechat();
        if (wechat == null || wechat.getOpenAppId() == null || wechat.getOpenAppId().trim().isEmpty()
                || wechat.getOpenAppSecret() == null || wechat.getOpenAppSecret().trim().isEmpty()
                || wechat.getOpenRedirectUri() == null || wechat.getOpenRedirectUri().trim().isEmpty()) {
            throw AppException.badRequest("wechat open platform config not configured "
                    + "(WECHAT_OPEN_APP_ID / WECHAT_OPEN_APP_SECRET / WECHAT_OPEN_REDIRECT_URI)");
        }
    }

    /** 生成扫码授权页 URL（connect/qrconnect）与一次性 state；gatewayCode 非空时回调到 H5 绑定页。 */
    public java.util.Map<String, String> qrConnectUrl(String gatewayCode) {
        requireOpenConfig();
        AuthProperties.Wechat wechat = properties.getWechat();
        String redirectUri = wechat.getOpenRedirectUri().trim();
        if (gatewayCode != null && !gatewayCode.trim().isEmpty()) {
            // H5 绑定页与 web 登录回调同域（nginx 路由），复用回调地址的 scheme+host
            java.net.URI base = java.net.URI.create(redirectUri);
            String h5 = base.getScheme() + "://" + base.getRawAuthority() + "/m/gw.html?g="
                    + java.net.URLEncoder.encode(gatewayCode.trim(), java.nio.charset.StandardCharsets.UTF_8);
            redirectUri = h5;
        }
        String state = randomState();
        // redirect_uri 内嵌 query（g=网关编码）必须整体编码，否则外层 query 被截断；
        // UriComponentsBuilder 不会编码值中的 ':' '/' '?'，这里显式 URLEncoder。
        String encodedRedirect = java.net.URLEncoder.encode(redirectUri, java.nio.charset.StandardCharsets.UTF_8)
                .replace("+", "%20");
        String url = QRCONNECT_URL
                + "?appid=" + wechat.getOpenAppId()
                + "&redirect_uri=" + encodedRedirect
                + "&response_type=code&scope=snsapi_login&state=" + state
                + "#wechat_redirect";
        java.util.Map<String, String> result = new java.util.LinkedHashMap<>();
        result.put("url", url);
        result.put("state", state);
        return result;
    }

    /** 开放平台 oauth2 code 换 openid/unionid（网站应用 snsapi_login）。 */
    public com.iot.api.auth.WechatOpenIdentity exchangeOpenCode(String code) {
        requireOpenConfig();
        AuthProperties.Wechat wechat = properties.getWechat();
        String url = UriComponentsBuilder.fromHttpUrl(OPEN_OAUTH2_TOKEN_URL)
                .queryParam("appid", wechat.getOpenAppId())
                .queryParam("secret", wechat.getOpenAppSecret())
                .queryParam("code", code)
                .queryParam("grant_type", "authorization_code")
                .toUriString();
        ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
        JsonNode json;
        try {
            json = objectMapper.readTree(response.getBody());
        } catch (Exception e) {
            throw AppException.badRequest("invalid wechat oauth2 response");
        }
        String openid = text(json, "openid");
        if (openid == null || openid.isEmpty()) {
            log.warn("wechat open oauth2 failed: errcode={} errmsg={}",
                    json.path("errcode").asInt(0), json.path("errmsg").asText());
            throw AppException.unauthorized("wechat open login failed: " + json.path("errmsg").asText());
        }
        return com.iot.api.auth.WechatOpenIdentity.of(openid, text(json, "unionid"));
    }

    /** web 扫码登录：换 openid 后按已有账号签发；无账号或无机构归属返回 null（由调用方提示，不建号）。 */
    public User resolveWebLoginUser(String code) {
        com.iot.api.auth.WechatOpenIdentity identity = exchangeOpenCode(code);
        return authService.findByOpenid(identity.getOpenid());
    }

    /** 小程序 wx.login code 换 openid/unionid（网关扫码绑定编排用；code 微信一次性）。 */
    public com.iot.api.auth.WechatOpenIdentity resolveMiniCode(String code) {
        requireWechatConfig();
        JsonNode session = callJscode2Session(code);
        String openid = text(session, "openid");
        if (openid == null || openid.isEmpty()) {
            log.warn("wechat mini openid resolve failed: errcode={} errmsg={}",
                    text(session, "errcode"), text(session, "errmsg"));
            throw AppException.unauthorized("wechat login failed: " + text(session, "errmsg"));
        }
        return com.iot.api.auth.WechatOpenIdentity.of(openid, text(session, "unionid"));
    }

    /** 生成自定义 scene 的小程序码 PNG（平台网关绑定码 scene=g=<gatewayCode>）。 */
    public byte[] generateWxaQrCodeBytes(String scene) {
        requireWechatConfig();
        return generateWxaQrCode(scene);
    }

    // ===== 小程序码扫码登录（web 登录页弹窗轮询，参考 mini_uniapp 的 wx.login code2session） =====

    /**
     * 生成扫码登录小程序码：创建一次性登录 ticket（Redis 短期存储），
     * 调 getwxacodeunlimit 生成 scene=t=<ticket> 的小程序码 PNG。
     * 返回 {ticket, imageBase64, expiresInSeconds}。
     */
    public java.util.Map<String, Object> createQrLoginCode() {
        requireWechatConfig();
        AuthProperties.Wechat wechat = properties.getWechat();
        long ttlMs = wechat.getWxaQrTicketTtlMs();
        // scene ≤ 32 字符（微信 40169），"t="+ticket 需留 2 字符给前缀
        String ticket = randomState(30);
        byte[] png = generateWxaQrCode("t=" + ticket);
        redis.opsForValue().set(qrTicketKey(ticket), QR_PENDING, ttlMs, TimeUnit.MILLISECONDS);
        java.util.Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("ticket", ticket);
        result.put("imageBase64", Base64.getEncoder().encodeToString(png));
        result.put("expiresInSeconds", ttlMs / 1000);
        return result;
    }

    /**
     * 小程序确认扫码登录：wx.login code 换 openid，仅"已存在且已归属机构"的用户将 ticket
     * 置为 CONFIRMED:<userId>；无用户/无机构置 NO_ORG（不建号，保持 WECHAT_NO_ORG 契约）。
     * 返回 OK / NO_ORG；ticket 缺失或已过期抛 badRequest。
     */
    public String confirmQrLogin(String ticket, String code) {
        requireWechatConfig();
        if (ticket == null || ticket.trim().isEmpty()) {
            throw AppException.badRequest("ticket is required");
        }
        String key = qrTicketKey(ticket.trim());
        String value = redis.opsForValue().get(key);
        if (value == null) {
            log.warn("wechat qr login confirm failed: reason=ticket-invalid-or-expired");
            throw AppException.badRequest("qr login ticket expired or invalid");
        }
        if (QR_CONFIRMED_PREFIX.regionMatches(0, value, 0, QR_CONFIRMED_PREFIX.length())) {
            return "OK";
        }
        if (QR_NO_ORG.equals(value)) {
            return "NO_ORG";
        }
        JsonNode session = callJscode2Session(code);
        String openid = text(session, "openid");
        if (openid == null || openid.isEmpty()) {
            log.warn("wechat qr confirm jscode2session failed: errcode={} errmsg={}",
                    text(session, "errcode"), text(session, "errmsg"));
            throw AppException.unauthorized("wechat login failed: " + text(session, "errmsg"));
        }
        User user = authService.findByOpenid(openid);
        long ttlMs = properties.getWechat().getWxaQrTicketTtlMs();
        if (user != null && user.getOrgCode() != null && !user.getOrgCode().isEmpty()) {
            redis.opsForValue().set(key, QR_CONFIRMED_PREFIX + user.getId(), ttlMs, TimeUnit.MILLISECONDS);
            log.info("wechat qr login confirmed: userId={}", user.getId());
            return "OK";
        }
        redis.opsForValue().set(key, QR_NO_ORG, ttlMs, TimeUnit.MILLISECONDS);
        log.info("wechat qr login confirm rejected: reason=no-org openid={}", openid);
        return "NO_ORG";
    }

    /**
     * web 轮询扫码登录状态。PENDING→WAITING；NO_ORG→NO_ORG（消费）；
     * CONFIRMED:<userId>→签发令牌并原子消费（getAndDelete 保证仅一个轮询拿到 token）；
     * ticket 不存在→EXPIRED。
     */
    public java.util.Map<String, Object> pollQrLogin(String ticket, String ip) {
        if (ticket == null || ticket.trim().isEmpty()) {
            throw AppException.badRequest("ticket is required");
        }
        String key = qrTicketKey(ticket.trim());
        String value = redis.opsForValue().get(key);
        java.util.Map<String, Object> result = new java.util.LinkedHashMap<>();
        if (value == null) {
            result.put("status", "EXPIRED");
            return result;
        }
        if (QR_PENDING.equals(value)) {
            result.put("status", "WAITING");
            return result;
        }
        if (QR_NO_ORG.equals(value)) {
            redis.delete(key);
            result.put("status", "NO_ORG");
            return result;
        }
        if (!value.startsWith(QR_CONFIRMED_PREFIX)) {
            result.put("status", "EXPIRED");
            return result;
        }
        String actual = redis.opsForValue().getAndDelete(key);
        if (!value.equals(actual)) {
            // 并发轮询已被其他请求消费
            result.put("status", "WAITING");
            return result;
        }
        String userId = value.substring(QR_CONFIRMED_PREFIX.length());
        AuthDtos.TokenResponse tokens = authService.issueTokensById(userId, "web", null, ip);
        result.put("status", "CONFIRMED");
        result.put("token", objectMapper.convertValue(tokens,
                objectMapper.getTypeFactory().constructMapType(java.util.LinkedHashMap.class, String.class, Object.class)));
        return result;
    }

    /** getwxacodeunlimit 生成小程序码 PNG；微信返回 JSON（errcode）时抛异常。 */
    private byte[] generateWxaQrCode(String scene) {
        AuthProperties.Wechat wechat = properties.getWechat();
        String accessToken = fetchAccessToken();
        String url = UriComponentsBuilder.fromHttpUrl(WXA_QRCODE_URL)
                .queryParam("access_token", accessToken)
                .toUriString();
        String body = "{\"page\":\"" + escapeJson(wechat.getWxaQrPage())
                + "\",\"scene\":\"" + escapeJson(scene)
                + "\",\"env_version\":\"" + escapeJson(wechat.getWxaEnvVersion())
                + "\",\"width\":280,\"check_path\":false}";
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.setContentType(org.springframework.http.MediaType.APPLICATION_JSON);
        ResponseEntity<byte[]> response = restTemplate.postForEntity(url,
                new org.springframework.http.HttpEntity<>(body, headers), byte[].class);
        org.springframework.http.MediaType contentType = response.getHeaders().getContentType();
        if (contentType != null && contentType.isCompatibleWith(org.springframework.http.MediaType.APPLICATION_JSON)) {
            // 失败时微信返回 JSON 错误（如 41030 page 不存在、45009 超限额）
            String json = new String(response.getBody() == null ? new byte[0] : response.getBody(), StandardCharsets.UTF_8);
            log.warn("wechat wxa qrcode failed: {}", json);
            throw AppException.badRequest("wechat wxa qrcode failed");
        }
        byte[] png = response.getBody();
        if (png == null || png.length == 0) {
            throw AppException.badRequest("wechat wxa qrcode empty response");
        }
        return png;
    }

    private String qrTicketKey(String ticket) {
        return properties.getRedisPrefix() + "wxqr:" + ticket;
    }

    private String randomState() {
        return randomState(32);
    }

    private String randomState(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(Character.toUpperCase(Character.forDigit(secureRandom.nextInt(16), 16)));
        }
        return sb.toString();
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || value.isNull() ? null : value.asText();
    }

    private String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
