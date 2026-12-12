package com.iot.auth.wechat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.api.auth.AuthDtos;
import com.iot.api.auth.AppException;
import com.iot.auth.api.AuthService;
import com.iot.auth.config.AuthProperties;
import com.iot.auth.identity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 小程序码扫码登录单测：ticket 生命周期、一次性消费、NO_ORG 分支、小程序码生成失败。 */
public class WechatServiceQrLoginTest {

    private AuthProperties properties;
    private RestTemplate restTemplate;
    private AuthService authService;
    private StringRedisTemplate redis;
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> ops = mock(ValueOperations.class);
    private WechatService service;

    @BeforeEach
    public void setUp() {
        properties = new AuthProperties();
        AuthProperties.Wechat wechat = new AuthProperties.Wechat();
        wechat.setAppId("wx-mini-app");
        wechat.setAppSecret("wx-mini-secret");
        wechat.setWxaQrPage("pages/login/login");
        wechat.setWxaEnvVersion("release");
        properties.setWechat(wechat);
        restTemplate = mock(RestTemplate.class);
        authService = mock(AuthService.class);
        redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenReturn(ops);
        service = new WechatService(properties, authService, restTemplate, redis);
    }

    private void stubAccessToken() {
        when(restTemplate.getForEntity(contains("/cgi-bin/token"), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"access_token\":\"at-1\",\"expires_in\":7200}"));
    }

    private ResponseEntity<byte[]> pngResponse(byte[] png) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.IMAGE_PNG);
        return new ResponseEntity<>(png, headers, 200);
    }

    private ResponseEntity<byte[]> jsonError(int errcode, String errmsg) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body = new ObjectMapper().writeValueAsString(Map.of("errcode", errcode, "errmsg", errmsg));
        return new ResponseEntity<>(body.getBytes(), headers, 200);
    }

    @Test
    public void createQrLoginCodeReturnsTicketImageAndStoresPending() throws Exception {
        stubAccessToken();
        byte[] png = new byte[]{(byte) 0x89, 'P', 'N', 'G'};
        when(restTemplate.postForEntity(contains("/wxa/getwxacodeunlimit"), any(HttpEntity.class), eq(byte[].class)))
                .thenReturn(pngResponse(png));

        Map<String, Object> result = service.createQrLoginCode();

        String ticket = (String) result.get("ticket");
        assertNotNull(ticket);
        // scene="t="+ticket 不得超微信 32 字符上限
        assertEquals(30, ticket.length());
        assertTrue((Long) result.get("expiresInSeconds") > 0);
        assertNotNull(result.get("imageBase64"));

        // ticket 以 PENDING 状态短期存储
        @SuppressWarnings("unchecked")
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(ops).set(keyCaptor.capture(), eq("PENDING"), anyLong(), any(TimeUnit.class));
        assertTrue(keyCaptor.getValue().startsWith("auth:wxqr:"));

        // getwxacodeunlimit 携带 page/scene/env_version
        @SuppressWarnings("unchecked")
        ArgumentCaptor<HttpEntity<String>> entityCaptor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate).postForEntity(contains("/wxa/getwxacodeunlimit"), entityCaptor.capture(), eq(byte[].class));
        String body = entityCaptor.getValue().getBody();
        assertTrue(body.contains("\"page\":\"pages/login/login\""));
        assertTrue(body.contains("\"scene\":\"t=" + ticket + "\""));
        assertTrue(body.contains("\"env_version\":\"release\""));
        assertTrue(body.contains("\"check_path\":false"));
    }

    @Test
    public void createQrLoginCodeFailsOnWechatJsonError() throws Exception {
        stubAccessToken();
        when(restTemplate.postForEntity(contains("/wxa/getwxacodeunlimit"), any(HttpEntity.class), eq(byte[].class)))
                .thenReturn(jsonError(41030, "invalid page"));

        assertThrows(AppException.class, () -> service.createQrLoginCode());
        // 失败时不落 ticket（access_token 缓存除外）
        verify(ops, never()).set(contains("wxqr:"), anyString(), anyLong(), any(TimeUnit.class));
    }

    @Test
    public void confirmExpiredTicketThrows() {
        when(ops.get(anyString())).thenReturn(null);
        assertThrows(AppException.class, () -> service.confirmQrLogin("t1", "code-1"));
    }

    @Test
    public void confirmOrgUserMarksConfirmed() {
        when(ops.get(anyString())).thenReturn("PENDING");
        when(restTemplate.getForEntity(contains("/sns/jscode2session"), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"openid\":\"openid-1\"}"));
        User user = new User();
        user.setId("u1");
        user.setOrgCode("ORG001");
        when(authService.findByOpenid("openid-1")).thenReturn(user);

        String result = service.confirmQrLogin("t1", "code-1");

        assertEquals("OK", result);
        verify(ops).set(anyString(), eq("CONFIRMED:u1"), anyLong(), any(TimeUnit.class));
    }

    @Test
    public void confirmNoOrgUserMarksNoOrgWithoutCreating() {
        when(ops.get(anyString())).thenReturn("PENDING");
        when(restTemplate.getForEntity(contains("/sns/jscode2session"), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"openid\":\"openid-2\"}"));
        when(authService.findByOpenid("openid-2")).thenReturn(null);

        String result = service.confirmQrLogin("t1", "code-2");

        assertEquals("NO_ORG", result);
        verify(ops).set(anyString(), eq("NO_ORG"), anyLong(), any(TimeUnit.class));
        verify(authService, never()).createWechatUser(any(), any());
        verify(authService, never()).issueTokensById(any(), any(), any(), any());
    }

    @Test
    public void confirmIsIdempotentAfterConfirmed() {
        when(ops.get(anyString())).thenReturn("CONFIRMED:u1");
        assertEquals("OK", service.confirmQrLogin("t1", "code-again"));
        // 不再调用 jscode2session
        verify(restTemplate, never()).getForEntity(contains("/sns/jscode2session"), eq(String.class));
    }

    @Test
    public void pollReturnsWaitingWithoutConsumingTicket() {
        when(ops.get(anyString())).thenReturn("PENDING");

        Map<String, Object> result = service.pollQrLogin("t1", "127.0.0.1");

        assertEquals("WAITING", result.get("status"));
        verify(redis, never()).delete(anyString());
    }

    @Test
    public void pollConsumesConfirmedTicketAndIssuesTokensOnce() {
        String key = "auth:wxqr:t1";
        when(ops.get(key)).thenReturn("CONFIRMED:u1");
        when(ops.getAndDelete(key)).thenReturn("CONFIRMED:u1");
        AuthDtos.TokenResponse tokens = new AuthDtos.TokenResponse();
        tokens.setAccessToken("at-web");
        tokens.setRefreshToken("rt-web");
        when(authService.issueTokensById("u1", "web", null, "127.0.0.1")).thenReturn(tokens);

        Map<String, Object> first = service.pollQrLogin("t1", "127.0.0.1");
        assertEquals("CONFIRMED", first.get("status"));
        @SuppressWarnings("unchecked")
        Map<String, Object> token = (Map<String, Object>) first.get("token");
        assertEquals("at-web", token.get("accessToken"));

        // 并发/重复轮询被其他请求消费后不再发 token
        when(ops.getAndDelete(key)).thenReturn(null);
        Map<String, Object> second = service.pollQrLogin("t1", "127.0.0.1");
        assertNotEquals("CONFIRMED", second.get("status"));
    }

    @Test
    public void pollExpiredTicketReturnsExpired() {
        when(ops.get(anyString())).thenReturn(null);

        Map<String, Object> result = service.pollQrLogin("gone", "127.0.0.1");

        assertEquals("EXPIRED", result.get("status"));
    }

    @Test
    public void pollNoOrgConsumesTicket() {
        when(ops.get(anyString())).thenReturn("NO_ORG");

        Map<String, Object> result = service.pollQrLogin("t1", "127.0.0.1");

        assertEquals("NO_ORG", result.get("status"));
        verify(redis).delete(anyString());
    }

    @Test
    public void accessTokenIsCachedInRedis() {
        stubAccessToken();
        byte[] png = new byte[]{'P'};
        when(restTemplate.postForEntity(contains("/wxa/getwxacodeunlimit"), any(HttpEntity.class), eq(byte[].class)))
                .thenReturn(pngResponse(png));
        when(ops.get("auth:wxa:access_token")).thenReturn("cached-token");

        service.createQrLoginCode();

        // 命中缓存：不再请求 cgi-bin/token，getwxacodeunlimit 用缓存 token
        verify(restTemplate, never()).getForEntity(contains("/cgi-bin/token"), eq(String.class));
        verify(restTemplate).postForEntity(contains("access_token=cached-token"), any(HttpEntity.class), eq(byte[].class));
    }

    @Test
    public void ticketIsRandomPerRequest() throws Exception {
        stubAccessToken();
        byte[] png = new byte[]{'P'};
        when(restTemplate.postForEntity(contains("/wxa/getwxacodeunlimit"), any(HttpEntity.class), eq(byte[].class)))
                .thenReturn(pngResponse(png));

        String t1 = (String) service.createQrLoginCode().get("ticket");
        String t2 = (String) service.createQrLoginCode().get("ticket");
        assertNotEquals(t1, t2);
    }
}
