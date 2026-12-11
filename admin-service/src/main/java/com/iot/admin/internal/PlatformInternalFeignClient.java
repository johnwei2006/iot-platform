package com.iot.admin.internal;

import com.iot.api.auth.ApiResponse;
import com.iot.api.auth.InternalHmacRequestInterceptor;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.util.Map;

/**
 * platform_java 内部 API Feign 契约（/internal/gateways）。
 * 复用 {@link InternalHmacRequestInterceptor}（admin_service 身份 + HMAC 签名），
 * platform_java 侧 InternalAuthFilter 以同一 AUTH_SERVICE_ADMIN_SECRET 校验。
 */
@FeignClient(name = "platform-internal", url = "${platform.service.base-url:http://localhost:9002}",
        configuration = InternalHmacRequestInterceptor.class)
public interface PlatformInternalFeignClient {

    /** 网关存在性与绑定状态查询（orgCode 为空表示未绑定）。 */
    @GetMapping("/internal/gateways/{code}")
    ApiResponse<Map<String, Object>> getGateway(@PathVariable("code") String code);

    /** 绑定网关到机构（operatorType=WECHAT）。 */
    @PostMapping("/internal/gateways/{code}/bind")
    ApiResponse<Map<String, Object>> bindGateway(@PathVariable("code") String code,
                                                 @RequestBody Map<String, Object> body);
}
