package com.iot.platform.controller.internal;

import com.iot.api.auth.ApiResponse;
import com.iot.platform.common.ResultCode;
import com.iot.platform.model.Gateway;
import com.iot.platform.service.gateway.GatewayBindService;
import com.iot.platform.service.gateway.GatewayService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 网关内部 API（/internal/gateways，经 InternalAuthFilter HMAC 鉴权），
 * 仅供 admin-service 编排微信扫码绑定调用，不对外暴露。
 */
@RestController
@RequestMapping("/internal/gateways")
public class InternalGatewayController {

    private final GatewayBindService gatewayBindService;
    private final GatewayService gatewayService;

    public InternalGatewayController(GatewayBindService gatewayBindService, GatewayService gatewayService) {
        this.gatewayBindService = gatewayBindService;
        this.gatewayService = gatewayService;
    }

    /** 查询网关存在性与绑定状态（orgCode 为空表示未绑定）。 */
    @GetMapping("/{code}")
    public ApiResponse<Gateway> get(@PathVariable("code") String code) {
        Gateway gateway;
        try {
            gateway = gatewayBindService.getByCode(code);
        } catch (IllegalArgumentException e) {
            return ApiResponse.fail(ResultCode.NOT_FOUND.getCode(), e.getMessage());
        }
        return ApiResponse.success(masked(gateway));
    }

    /** 绑定网关到机构（微信扫码开通链路，operatorType=WECHAT）。 */
    @PostMapping("/{code}/bind")
    public ApiResponse<Gateway> bind(@PathVariable("code") String code,
                                     @RequestBody Map<String, String> body) {
        String orgCode = body.get("orgCode");
        String operatorType = body.getOrDefault("operatorType", "WECHAT");
        String operatorId = body.get("operatorId");
        try {
            Gateway gateway = gatewayBindService.bind(code, orgCode, operatorType, operatorId);
            return ApiResponse.success(masked(gateway));
        } catch (IllegalArgumentException e) {
            return ApiResponse.fail(ResultCode.BAD_REQUEST.getCode(), e.getMessage());
        } catch (IllegalStateException e) {
            return ApiResponse.fail(409, e.getMessage());
        }
    }

    private Gateway masked(Gateway gateway) {
        if (gateway.getAuthSecret() != null && !gateway.getAuthSecret().isEmpty()) {
            gateway.setAuthSecret(GatewayService.SECRET_MASK);
        }
        return gateway;
    }
}
