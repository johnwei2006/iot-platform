package com.iot.admin.gatewaybind;

import com.iot.admin.common.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 微信扫码绑定公开端点（/api/gateway-bind，JwtAuthFilter 白名单放行，无角色要求）。
 * 安全性依赖：微信授权 code 一次性 + H5 页 state 校验 + 网关未绑定条件更新。
 */
@RestController
@RequestMapping("/api/gateway-bind")
public class GatewayBindController {

    private final GatewayProvisionService provisionService;
    private final GatewayScanRateLimiter rateLimiter;

    public GatewayBindController(GatewayProvisionService provisionService, GatewayScanRateLimiter rateLimiter) {
        this.provisionService = provisionService;
        this.rateLimiter = rateLimiter;
    }

    /** 取 nginx 透传的真实来源 IP（经 /iot-api/ 反代时 remoteAddr 是本机）。 */
    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.trim().isEmpty()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    /** H5 确认绑定：{code: 微信授权码, gatewayCode, state}。 */
    @PostMapping("/confirm")
    public ApiResponse<Map<String, Object>> confirm(@RequestBody ConfirmRequest request,
                                                    HttpServletRequest http) {
        rateLimiter.check(clientIp(http), request.getGatewayCode());
        return ApiResponse.success(provisionService.confirmBind(
                request.getCode(), request.getGatewayCode(), request.getState()));
    }

    /**
     * 小程序扫码绑定（扫码直达小程序）：{code: wx.login 一次性码, gatewayCode}。
     * 返回 result=BOUND_SELF（网关已绑本人机构）/BOUND_OTHER（已被他人绑定，前端提示）/
     * BOUND（本次绑定成功）/PROVISIONED 语义并入 BOUND（provisioned=true）。
     */
    @PostMapping("/scan")
    public ApiResponse<Map<String, Object>> scan(@RequestBody ScanRequest request, HttpServletRequest http) {
        rateLimiter.check(clientIp(http), request.getGatewayCode());
        return ApiResponse.success(provisionService.scanBind(
                request.getCode(), request.getGatewayCode()));
    }

    public static class ConfirmRequest {
        private String code;
        private String gatewayCode;
        private String state;
        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
        public String getGatewayCode() { return gatewayCode; }
        public void setGatewayCode(String gatewayCode) { this.gatewayCode = gatewayCode; }
        public String getState() { return state; }
        public void setState(String state) { this.state = state; }
    }

    public static class ScanRequest {
        private String code;
        private String gatewayCode;
        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
        public String getGatewayCode() { return gatewayCode; }
        public void setGatewayCode(String gatewayCode) { this.gatewayCode = gatewayCode; }
    }
}
