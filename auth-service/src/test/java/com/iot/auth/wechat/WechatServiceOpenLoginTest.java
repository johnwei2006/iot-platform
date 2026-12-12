package com.iot.auth.wechat;

import com.iot.auth.config.AuthProperties;
import com.iot.auth.identity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 开放平台扫码登录新逻辑单测：qrconnect URL、code 换 openid、resolveWebLoginUser 分支。 */
public class WechatServiceOpenLoginTest {

    private AuthProperties properties;
    private RestTemplate restTemplate;
    private WechatService service;

    @BeforeEach
    public void setUp() {
        properties = new AuthProperties();
        AuthProperties.Wechat wechat = new AuthProperties.Wechat();
        wechat.setOpenAppId("wx-open-app");
        wechat.setOpenAppSecret("wx-open-secret");
        wechat.setOpenRedirectUri("https://iot.example.com/sso/wechat-callback");
        properties.setWechat(wechat);
        restTemplate = mock(RestTemplate.class);
        service = new WechatService(properties, mock(com.iot.auth.api.AuthService.class), restTemplate,
                mock(org.springframework.data.redis.core.StringRedisTemplate.class));
    }

    @Test
    public void qrConnectUrlContainsAppidScopeStateAndGatewayRedirect() {
        Map<String, String> result = service.qrConnectUrl("GW0001");

        String url = result.get("url");
        assertNotNull(url);
        assertTrue(url.startsWith("https://open.weixin.qq.com/connect/qrconnect"));
        assertTrue(url.contains("appid=wx-open-app"));
        assertTrue(url.contains("scope=snsapi_login"));
        assertTrue(url.contains(
                "redirect_uri=https%3A%2F%2Fiot.example.com%2Fm%2Fgw.html%3Fg%3DGW0001"));
        assertNotNull(result.get("state"));
        assertEquals(32, result.get("state").length());
    }

    @Test
    public void qrConnectUrlWithoutGatewayKeepsConfiguredRedirect() {
        Map<String, String> result = service.qrConnectUrl(null);

        assertTrue(result.get("url").contains(
                "redirect_uri=https%3A%2F%2Fiot.example.com%2Fsso%2Fwechat-callback"));
    }

    @Test
    public void qrConnectUrlRequiresOpenConfig() {
        properties.setWechat(new AuthProperties.Wechat());
        assertThrows(RuntimeException.class, () -> service.qrConnectUrl(null));
    }

    @Test
    public void exchangeOpenCodeReturnsIdentity() {
        when(restTemplate.getForEntity(contains("/sns/oauth2/access_token"), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"openid\":\"openid-1\",\"unionid\":\"union-1\"}"));

        com.iot.api.auth.WechatOpenIdentity identity = service.exchangeOpenCode("code-1");

        assertEquals("openid-1", identity.getOpenid());
        assertEquals("union-1", identity.getUnionid());
    }

    @Test
    public void exchangeOpenCodeRejectsWechatError() {
        when(restTemplate.getForEntity(contains("/sns/oauth2/access_token"), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"errcode\":40029,\"errmsg\":\"invalid code\"}"));

        assertThrows(RuntimeException.class, () -> service.exchangeOpenCode("bad-code"));
    }

    @Test
    public void resolveWebLoginUserReturnsExistingUserOrNullWithoutCreating() {
        when(restTemplate.getForEntity(contains("/sns/oauth2/access_token"), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"openid\":\"openid-1\"}"));
        com.iot.auth.api.AuthService authService = mock(com.iot.auth.api.AuthService.class);
        service = new WechatService(properties, authService, restTemplate,
                mock(org.springframework.data.redis.core.StringRedisTemplate.class));

        User existing = new User();
        existing.setOpenid("openid-1");
        when(authService.findByOpenid("openid-1")).thenReturn(existing);
        assertEquals(existing, service.resolveWebLoginUser("code-1"));

        when(authService.findByOpenid("openid-1")).thenReturn(null);
        assertNull(service.resolveWebLoginUser("code-1"));
        // 关键行为：不创建新用户（web 扫码登录非机构用户直接提示）
        org.mockito.Mockito.verify(authService, org.mockito.Mockito.never())
                .createWechatUser(any(), any());
    }
}
