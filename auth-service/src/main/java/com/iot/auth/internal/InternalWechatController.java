package com.iot.auth.internal;

import com.iot.api.auth.ApiResponse;
import com.iot.api.auth.WechatOpenIdentity;
import com.iot.auth.wechat.WechatService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 微信开放平台内部 API（/internal/wechat，经 InternalAuthFilter HMAC 鉴权）：
 * admin-service 扫码开通编排用它换取 openid（AppSecret 只在 auth-service 持有）。
 */
@RestController
@RequestMapping("/internal/wechat")
public class InternalWechatController {

    private final WechatService wechatService;

    public InternalWechatController(WechatService wechatService) {
        this.wechatService = wechatService;
    }

    /** 开放平台授权 code 换 openid/unionid（code 由微信保证一次性，天然防重放）。 */
    @PostMapping("/openid-resolve")
    public ApiResponse<WechatOpenIdentity> openidResolve(@RequestBody Map<String, String> body) {
        String code = body == null ? null : body.get("code");
        if (code == null || code.trim().isEmpty()) {
            return ApiResponse.fail(400, "code is required");
        }
        return ApiResponse.success(wechatService.exchangeOpenCode(code.trim()));
    }

    /** 小程序 wx.login code 换 openid/unionid（网关扫码绑定编排用；code 微信一次性）。 */
    @PostMapping("/mini-openid-resolve")
    public ApiResponse<WechatOpenIdentity> miniOpenidResolve(@RequestBody Map<String, String> body) {
        String code = body == null ? null : body.get("code");
        if (code == null || code.trim().isEmpty()) {
            return ApiResponse.fail(400, "code is required");
        }
        return ApiResponse.success(wechatService.resolveMiniCode(code.trim()));
    }

    /** getwxacodeunlimit 生成自定义 scene 的小程序码；返回 {imageBase64}。 */
    @PostMapping("/wxa-qrcode")
    public ApiResponse<Map<String, Object>> wxaQrCode(@RequestBody Map<String, String> body) {
        String scene = body == null ? null : body.get("scene");
        if (scene == null || scene.trim().isEmpty()) {
            return ApiResponse.fail(400, "scene is required");
        }
        byte[] png = wechatService.generateWxaQrCodeBytes(scene.trim());
        Map<String, Object> data = new java.util.LinkedHashMap<>();
        data.put("imageBase64", java.util.Base64.getEncoder().encodeToString(png));
        return ApiResponse.success(data);
    }
}
