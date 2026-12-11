package com.iot.platform.internal;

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

/**
 * 内部服务 HMAC 鉴权过滤器（仅作用于 /internal/**），
 * 契约与 auth-service InternalAuthFilter 一致：
 * 校验 X-Service-Id 已注册、X-Timestamp 在 ±5 分钟内、X-Signature 常量时间比对。
 * 当前仅注册 admin_service（密钥与 auth-service service-keys 同一部署变量 AUTH_SERVICE_ADMIN_SECRET）。
 * 失败统一返回 401 JSON；其余路径直接放行。
 */
@Component
public class InternalAuthFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(InternalAuthFilter.class);
    private static final String ADMIN_SERVICE_ID = "admin_service";

    private final String adminServiceSecret;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public InternalAuthFilter(@Value("${app.internal.service-keys.admin_service:}") String adminServiceSecret) {
        this.adminServiceSecret = adminServiceSecret;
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
            log.warn("Internal auth rejected: reason=missing-headers method={} path={}",
                    request.getMethod(), request.getRequestURI());
            writeUnauthorized(response, "missing internal auth headers");
            return;
        }
        String secret = ADMIN_SERVICE_ID.equals(serviceId) ? adminServiceSecret : null;
        if (secret == null || secret.isEmpty()) {
            log.warn("Internal call from unregistered service: {}", serviceId);
            writeUnauthorized(response, "unknown service id");
            return;
        }
        long ts;
        try {
            ts = Long.parseLong(timestamp.trim());
        } catch (NumberFormatException e) {
            log.warn("Internal auth rejected: reason=invalid-timestamp service={} path={}",
                    serviceId, request.getRequestURI());
            writeUnauthorized(response, "invalid timestamp");
            return;
        }
        if (Math.abs(System.currentTimeMillis() - ts) > HmacSigner.TIMESTAMP_TOLERANCE_MS) {
            log.warn("Internal auth rejected: reason=timestamp-out-of-range service={} path={}",
                    serviceId, request.getRequestURI());
            writeUnauthorized(response, "timestamp out of range");
            return;
        }
        byte[] body = CachedBodyRequest.readBody(request);
        String expected = HmacSigner.sign(secret, serviceId, timestamp.trim(),
                request.getMethod().toUpperCase(), request.getRequestURI(), body);
        if (!HmacSigner.verify(expected, signature)) {
            log.warn("Internal HMAC signature mismatch: service={} path={}", serviceId, request.getRequestURI());
            writeUnauthorized(response, "invalid signature");
            return;
        }
        chain.doFilter(new CachedBodyRequest(request, body), response);
    }

    private void writeUnauthorized(HttpServletResponse response, String message) throws IOException {
        response.setStatus(401);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(ApiResponse.fail(401, message)));
    }
}
