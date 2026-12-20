package com.iot.messagemanager.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.api.auth.ApiResponse;
import com.iot.api.auth.AuthDtos;
import com.iot.api.auth.AuthFeignClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * 用户侧令牌校验：通过 auth-service /api/auth/verify 远程验签（fail-closed）。
 * /internal/** 由 InternalAuthFilter 独立校验 HMAC，此处跳过。
 */
@Component
public class JwtFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtFilter.class);
    private static final List<String> WHITE_LIST = Arrays.asList(
            "/internal/**", "/health", "/actuator/**", "/error", "/favicon.ico");

    private final AuthFeignClient authFeignClient;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AntPathMatcher matcher = new AntPathMatcher();

    public JwtFilter(AuthFeignClient authFeignClient) {
        this.authFeignClient = authFeignClient;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        if (path == null) {
            return false;
        }
        for (String pattern : WHITE_LIST) {
            if (matcher.match(pattern, path)) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            reject(response, 401, "missing Authorization header");
            return;
        }
        try {
            ApiResponse<AuthDtos.VerifyResponse> result =
                    authFeignClient.verify(header, "{}");
            if (result == null || result.getCode() != com.iot.api.auth.ResultCode.SUCCESS.getCode()
                    || result.getData() == null) {
                reject(response, 401, result == null ? "auth unavailable" : result.getMessage());
                return;
            }
            AuthDtos.VerifyResponse v = result.getData();
            request.setAttribute("subject", v.getSubject());
            request.setAttribute("roles", v.getRoles());
            request.setAttribute("org", v.getOrg());
            chain.doFilter(request, response);
        } catch (Exception e) {
            log.warn("Token verification failed", e);
            reject(response, 503, "auth service unavailable");
        }
    }

    private void reject(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(ApiResponse.fail(status, message)));
    }
}
