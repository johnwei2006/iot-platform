package com.iot.thirdparty.rest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.thirdparty.model.ThirdEndpoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;

/**
 * 厂商 REST 调用封装：统一鉴权头（Bearer / X-Access-Token + X-Tenant-Id）、
 * 超时、401 自动重新登录重试一次。路径以 endpoint.rest_base_url 为基址。
 */
@Component
public class VendorRestClient {

    private static final Logger log = LoggerFactory.getLogger(VendorRestClient.class);

    private final RestTemplate restTemplate;
    private final TokenManager tokenManager;
    private final ObjectMapper mapper = new ObjectMapper();

    public VendorRestClient(RestTemplate restTemplate, TokenManager tokenManager) {
        this.restTemplate = restTemplate;
        this.tokenManager = tokenManager;
    }

    /** GET 拉取；返回 JSON 树。 */
    public JsonNode get(ThirdEndpoint endpoint, String path, Map<String, Object> query) {
        String url = endpoint.getRestBaseUrl() + path;
        if (query != null && !query.isEmpty()) {
            UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(url);
            query.forEach((k, v) -> {
                if (v != null) {
                    builder.queryParam(k, v);
                }
            });
            url = builder.build().toUriString();
        }
        return exchange(endpoint, url, HttpMethod.GET, null, true);
    }

    /** POST 拉取/下发；bodyMap 序列化为 JSON。 */
    public JsonNode post(ThirdEndpoint endpoint, String path, Map<String, Object> bodyMap) {
        String body = null;
        try {
            if (bodyMap != null) {
                body = mapper.writeValueAsString(bodyMap);
            }
        } catch (Exception e) {
            throw new IllegalStateException("failed to serialize vendor request body", e);
        }
        return exchange(endpoint, endpoint.getRestBaseUrl() + path, HttpMethod.POST, body, true);
    }

    /** 原始字符串 POST（控制模板渲染后的 JSON），M3 用。 */
    public JsonNode postRaw(ThirdEndpoint endpoint, String path, String body) {
        return exchange(endpoint, endpoint.getRestBaseUrl() + path, HttpMethod.POST, body, true);
    }

    private JsonNode exchange(ThirdEndpoint endpoint, String url, HttpMethod method,
                              String body, boolean retryOn401) {
        try {
            HttpHeaders headers = authHeaders(endpoint);
            if (body != null) {
                headers.setContentType(MediaType.APPLICATION_JSON);
            }
            ResponseEntity<String> response = restTemplate.exchange(url, method,
                    new HttpEntity<>(body, headers), String.class);
            return mapper.readTree(response.getBody());
        } catch (HttpClientErrorException.Unauthorized e) {
            if (!retryOn401) {
                throw e;
            }
            log.warn("vendor token expired, relogin and retry: vendor={} url={}", endpoint.getVendorCode(), url);
            tokenManager.invalidate(endpoint.getId());
            return exchange(endpoint, url, method, body, false);
        } catch (Exception e) {
            throw new IllegalStateException("vendor request failed: vendor=" + endpoint.getVendorCode()
                    + " url=" + url + " reason=" + e.getMessage(), e);
        }
    }

    private HttpHeaders authHeaders(ThirdEndpoint endpoint) {
        HttpHeaders headers = new HttpHeaders();
        String token = tokenManager.getToken(endpoint);
        if (token != null && !token.isEmpty()) {
            if ("HUIER".equalsIgnoreCase(endpoint.getVendorCode())) {
                headers.set("X-Access-Token", token);
                if (endpoint.getTenantId() != null && !endpoint.getTenantId().isEmpty()) {
                    headers.set("X-Tenant-Id", endpoint.getTenantId());
                }
            } else {
                headers.set(HttpHeaders.AUTHORIZATION, "Bearer " + token);
            }
        }
        return headers;
    }
}
