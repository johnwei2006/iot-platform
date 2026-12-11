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
}
