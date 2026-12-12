package com.iot.auth.wechat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.api.auth.AppException;
import com.iot.api.auth.ResultCode;
import com.iot.api.auth.WechatOpenIdentity;
import com.iot.auth.api.AuthService;
import com.iot.auth.config.AuthProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 网关扫码绑定支撑单测：小程序 code 换 openid 与自定义 scene 小程序码生成。 */
public class WechatServiceScanBindTest {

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

    @Test
    public void resolveMiniCodeReturnsOpenidAndUnionid() {
        when(restTemplate.getForEntity(contains("/sns/jscode2session"), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"openid\":\"openid-abc\",\"unionid\":\"union-1\"}"));

        WechatOpenIdentity identity = service.resolveMiniCode("wx-code-1");

        assertEquals("openid-abc", identity.getOpenid());
        assertEquals("union-1", identity.getUnionid());
    }

    @Test
    public void resolveMiniCodeFailsWithoutOpenid() {
        when(restTemplate.getForEntity(contains("/sns/jscode2session"), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"errcode\":40029,\"errmsg\":\"invalid code\"}"));

        AppException e = assertThrows(AppException.class, () -> service.resolveMiniCode("bad-code"));
        assertEquals(ResultCode.UNAUTHORIZED, e.getResultCode());
    }

    @Test
    public void generateWxaQrCodeBytesReturnsPng() {
        when(restTemplate.getForEntity(contains("/cgi-bin/token"), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"access_token\":\"at-1\",\"expires_in\":7200}"));
        byte[] png = new byte[]{(byte) 0x89, 'P', 'N', 'G'};
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.IMAGE_PNG);
        when(restTemplate.postForEntity(contains("/wxa/getwxacodeunlimit"), any(HttpEntity.class), eq(byte[].class)))
                .thenReturn(new ResponseEntity<>(png, headers, 200));

        assertArrayEquals(png, service.generateWxaQrCodeBytes("g=GW0001"));
    }

    @Test
    public void generateWxaQrCodeBytesFailsOnWechatJsonError() throws Exception {
        when(restTemplate.getForEntity(contains("/cgi-bin/token"), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"access_token\":\"at-1\",\"expires_in\":7200}"));
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        String body = new ObjectMapper().writeValueAsString(Map.of("errcode", 41030, "errmsg", "invalid page"));
        when(restTemplate.postForEntity(contains("/wxa/getwxacodeunlimit"), any(HttpEntity.class), eq(byte[].class)))
                .thenReturn(new ResponseEntity<>(body.getBytes(), headers, 200));

        assertThrows(AppException.class, () -> service.generateWxaQrCodeBytes("g=GW0001"));
    }

    @Test
    public void resolveMiniCodeRequiresWechatConfig() {
        properties.setWechat(new AuthProperties.Wechat());
        assertThrows(AppException.class, () -> service.resolveMiniCode("wx-code-1"));
    }
}
