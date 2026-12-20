package com.iot.messagemanager.internal;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.api.auth.ApiResponse;
import com.iot.api.auth.HmacSigner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** /internal/** 的 HMAC 鉴权：serviceId 白名单 + ±5 分钟时间戳 + 常量时间签名比对。 */
@Component
public class InternalAuthFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(InternalAuthFilter.class);

    private final Map<String, String> serviceKeys = new HashMap<>();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public InternalAuthFilter(
            @Value("${app.internal.service-keys.platform_java:}") String platformSecret,
            @Value("${app.internal.service-keys.admin_service:}") String adminSecret) {
        if (platformSecret != null && !platformSecret.isEmpty()) {
            serviceKeys.put("platform_java", platformSecret);
        }
        if (adminSecret != null && !adminSecret.isEmpty()) {
            serviceKeys.put("admin_service", adminSecret);
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        return path == null || !path.startsWith("/internal/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String serviceId = request.getHeader(HmacSigner.HEADER_SERVICE_ID);
        String timestamp = request.getHeader(HmacSigner.HEADER_TIMESTAMP);
        String signature = request.getHeader(HmacSigner.HEADER_SIGNATURE);
        if (serviceId == null || timestamp == null || signature == null) {
            reject(response, "missing internal auth headers");
            return;
        }
        String secret = serviceKeys.get(serviceId);
        if (secret == null || secret.isEmpty()) {
            reject(response, "unknown service id");
            return;
        }
        long ts;
        try {
            ts = Long.parseLong(timestamp.trim());
        } catch (NumberFormatException e) {
            reject(response, "invalid timestamp");
            return;
        }
        if (Math.abs(System.currentTimeMillis() - ts) > HmacSigner.TIMESTAMP_TOLERANCE_MS) {
            reject(response, "timestamp out of range");
            return;
        }
        byte[] body = CachedBodyRequest.readBody(request);
        String expected = HmacSigner.sign(secret, serviceId, timestamp.trim(),
                request.getMethod().toUpperCase(), request.getRequestURI(), body);
        if (!HmacSigner.verify(expected, signature)) {
            reject(response, "invalid signature");
            return;
        }
        chain.doFilter(new CachedBodyRequest(request, body), response);
    }

    private void reject(HttpServletResponse response, String message) throws IOException {
        log.warn("Internal auth rejected: {}", message);
        response.setStatus(401);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(ApiResponse.fail(401, message)));
    }
}
