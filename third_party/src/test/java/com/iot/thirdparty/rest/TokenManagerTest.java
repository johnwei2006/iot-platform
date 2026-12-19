package com.iot.thirdparty.rest;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.thirdparty.crypto.CryptoService;
import com.iot.thirdparty.model.ThirdEndpoint;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TokenManagerTest {

    @Mock
    private RestTemplate restTemplate;
    @Mock
    private CryptoService cryptoService;

    private ThirdEndpoint endpoint() {
        ThirdEndpoint endpoint = new ThirdEndpoint();
        endpoint.setId("e1");
        endpoint.setVendorCode("JSY");
        endpoint.setChannelType(ThirdEndpoint.CHANNEL_REST);
        endpoint.setDirection("PULL");
        endpoint.setAuthType("PASSWORD_LOGIN");
        endpoint.setRestBaseUrl("http://vendor");
        endpoint.setLoginPath("/login");
        endpoint.setUsernameEnc("uenc");
        endpoint.setPasswordEnc("penc");
        return endpoint;
    }

    @Test
    void extractsTokenFromCommonResponseShapes() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        assertEquals("root", TokenManager.extractToken(mapper.readTree("{\"token\":\"root\"}")));
        assertEquals("result", TokenManager.extractToken(mapper.readTree("{\"result\":{\"token\":\"result\"}}")));
        assertEquals("data", TokenManager.extractToken(mapper.readTree("{\"data\":{\"accessToken\":\"data\"}}")));
        assertNull(TokenManager.extractToken(mapper.readTree("{}")));
    }

    @Test
    void logsInOnceAndCachesToken() {
        when(cryptoService.decrypt("uenc")).thenReturn("user");
        when(cryptoService.decrypt("penc")).thenReturn("pass");
        when(restTemplate.exchange(eq("http://vendor/login"), eq(HttpMethod.POST),
                any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"token\":\"abc\",\"expiresIn\":7200}"));

        TokenManager manager = new TokenManager(restTemplate, cryptoService);
        ThirdEndpoint endpoint = endpoint();

        assertEquals("abc", manager.getToken(endpoint));
        assertEquals("abc", manager.getToken(endpoint));
        verify(restTemplate, times(1)).exchange(eq("http://vendor/login"), eq(HttpMethod.POST),
                any(HttpEntity.class), eq(String.class));
    }

    @Test
    void invalidateForcesRelogin() {
        when(cryptoService.decrypt("uenc")).thenReturn("user");
        when(cryptoService.decrypt("penc")).thenReturn("pass");
        when(restTemplate.exchange(eq("http://vendor/login"), eq(HttpMethod.POST),
                any(HttpEntity.class), eq(String.class)))
                .thenReturn(ResponseEntity.ok("{\"token\":\"t1\"}"))
                .thenReturn(ResponseEntity.ok("{\"token\":\"t2\"}"));

        TokenManager manager = new TokenManager(restTemplate, cryptoService);
        ThirdEndpoint endpoint = endpoint();

        assertEquals("t1", manager.getToken(endpoint));
        manager.invalidate("e1");
        assertEquals("t2", manager.getToken(endpoint));
        verify(restTemplate, times(2)).exchange(eq("http://vendor/login"), eq(HttpMethod.POST),
                any(HttpEntity.class), eq(String.class));
    }
}
