package com.iot.admin.access;

import com.iot.admin.common.IpUtil;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import org.mockito.ArgumentMatchers;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IpAddressResolverTest {

    @Test
    void formatsChineseAddress() {
        IpAddressResolver resolver = new IpAddressResolver(new RestTemplateBuilder());
        RestTemplate restTemplate = mock(RestTemplate.class);
        when(restTemplate.getForObject(any(URI.class), ArgumentMatchers.<Class<Map>>any())).thenReturn(Map.of(
                "status", "success", "country", "中国", "regionName", "北京市", "city", "北京"));
        ReflectionTestUtils.setField(resolver, "restTemplate", restTemplate);

        assertEquals("中国北京市-北京", resolver.resolve("222.128.81.18"));
    }

    @Test
    void failureAndPrivateIpReturnEmpty() {
        IpAddressResolver resolver = new IpAddressResolver(new RestTemplateBuilder());
        RestTemplate restTemplate = mock(RestTemplate.class);
        when(restTemplate.getForObject(any(URI.class), ArgumentMatchers.<Class<Map>>any())).thenThrow(new RuntimeException("timeout"));
        ReflectionTestUtils.setField(resolver, "restTemplate", restTemplate);

        assertEquals("", resolver.resolve("8.8.8.8"));
        assertEquals("", resolver.resolve("127.0.0.1"));
    }

    @Test
    void clientIpUsesFirstForwardedSegment() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader("X-Forwarded-For")).thenReturn("222.128.81.18, 10.0.0.1");
        assertEquals("222.128.81.18", IpUtil.clientIp(request));
        assertTrue(IpUtil.isGlobal("222.128.81.18"));
        assertFalse(IpUtil.isGlobal("10.1.2.3"));
        assertFalse(IpUtil.isGlobal("172.16.0.1"));
        assertFalse(IpUtil.isGlobal("::1"));
    }

    @SuppressWarnings("unchecked")
    private Class<Map> eqMap() {
        return (Class<Map>) (Class<?>) Map.class;
    }
}
