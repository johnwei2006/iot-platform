package com.iot.platform.security;

import com.iot.api.auth.ApiResponse;
import com.iot.api.auth.AuthInternalFeignClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * auth-service 小程序码客户端（/internal/wechat/wxa-qrcode，HMAC 鉴权）。
 * AppSecret 只在 auth-service 持有，platform_java 通过内部端点换取
 * scene=g={gatewayCode} 的网关绑定小程序码 PNG。
 */
@Component
public class WxaQrCodeClient {

    private static final Logger log = LoggerFactory.getLogger(WxaQrCodeClient.class);

    private final AuthInternalFeignClient feignClient;

    @Autowired
    public WxaQrCodeClient(AuthInternalFeignClient feignClient) {
        this.feignClient = feignClient;
    }

    /** 生成网关绑定小程序码 PNG（scene=g={gatewayCode}）；失败抛 RuntimeException（由调用方回退 H5 二维码）。 */
    public byte[] generateGatewayQrCode(String gatewayCode) {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("scene", "g=" + gatewayCode);
        ApiResponse<Map<String, Object>> response;
        try {
            response = feignClient.generateWxaQrCode(body);
        } catch (Exception e) {
            log.warn("auth service wxa qrcode call failed: {}", e.getMessage());
            throw new RuntimeException("auth service wxa qrcode call failed: " + e.getMessage(), e);
        }
        if (response == null || response.getCode() != 200 || response.getData() == null) {
            String message = response == null ? "empty response" : response.getMessage();
            throw new RuntimeException("auth service wxa qrcode failed: " + message);
        }
        String imageBase64 = response.getData().get("imageBase64") == null
                ? null : String.valueOf(response.getData().get("imageBase64"));
        if (imageBase64 == null || imageBase64.isEmpty()) {
            throw new RuntimeException("auth service wxa qrcode empty image");
        }
        try {
            return Base64.getDecoder().decode(imageBase64);
        } catch (IllegalArgumentException e) {
            throw new RuntimeException("auth service wxa qrcode invalid base64 image", e);
        }
    }
}
