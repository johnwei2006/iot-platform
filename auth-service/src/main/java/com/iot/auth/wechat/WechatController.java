package com.iot.auth.wechat;

import com.iot.api.auth.AuthDtos;
import com.iot.auth.api.AuthService;
import com.iot.auth.common.IpUtil;
import com.iot.api.auth.ApiResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import com.iot.auth.identity.User;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

/** 微信小程序登录与手机号绑定端点。 */
@RestController
@RequestMapping("/api/auth/wechat")
public class WechatController {

    private final WechatService wechatService;
    private final AuthService authService;

    @Autowired
    public WechatController(WechatService wechatService, AuthService authService) {
        this.wechatService = wechatService;
        this.authService = authService;
    }

    /** 小程序 wx.login 拿到的 code 换本平台令牌。 */
    @PostMapping("/login")
    public ApiResponse<AuthDtos.TokenResponse> login(@Valid @RequestBody WechatLoginRequest request,
                                                     HttpServletRequest httpRequest) {
        return ApiResponse.success(wechatService.login(request.getCode(),
                request.getClientId() == null ? "mini" : request.getClientId(),
                request.getDeviceId(), IpUtil.clientIp(httpRequest)));
    }

    /** getPhoneNumber 的 code 绑定手机号到当前登录用户。 */
    @PostMapping("/bindPhone")
    public ApiResponse<Void> bindPhone(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody BindPhoneRequest request) {
        String token = authorization == null || !authorization.startsWith("Bearer ")
                ? null : authorization.substring("Bearer ".length()).trim();
        String userId = authService.verify(token).getSubject();
        wechatService.bindPhone(userId, request.getCode());
        return ApiResponse.success(null);
    }

    /**
     * 生成开放平台扫码授权页 URL（connect/qrconnect）与一次性 state。
     * gatewayCode 非空 → 回调到网关绑定 H5 页（/m/gw.html?g=...）；否则回调到 web 登录回调路由。
     */
    @GetMapping("/qrconnect-url")
    public ApiResponse<java.util.Map<String, String>> qrConnectUrl(
            @RequestParam(value = "gatewayCode", required = false) String gatewayCode) {
        return ApiResponse.success(wechatService.qrConnectUrl(gatewayCode));
    }

    /**
     * web 微信扫码登录：开放平台授权 code 换 openid，仅给"已存在且已归属机构"的用户签发令牌。
     * 新微信用户 / 无机构归属不创建系统账号，返回 403 + WECHAT_NO_ORG 提示。
     */
    @PostMapping("/qrlogin")
    public ApiResponse<AuthDtos.TokenResponse> qrLogin(@Valid @RequestBody QrLoginRequest request,
                                                       HttpServletRequest httpRequest) {
        User user = wechatService.resolveWebLoginUser(request.getCode());
        if (user == null || user.getOrgCode() == null || user.getOrgCode().isEmpty()) {
            return ApiResponse.fail(403, "WECHAT_NO_ORG: 微信用户暂不支持直接创建系统账号，请扫网关二维码完成开通");
        }
        return ApiResponse.success(authService.issueTokensById(user.getId(),
                request.getClientId() == null ? "web" : request.getClientId(),
                request.getDeviceId(), IpUtil.clientIp(httpRequest)));
    }

    /**
     * web 扫码登录（小程序码方式）：生成一次性登录 ticket 与小程序码 PNG（scene=t=<ticket>）。
     * web 弹窗展示二维码并轮询 /qr/poll；小程序确认后签发。
     */
    @GetMapping("/qr/login-code")
    public ApiResponse<java.util.Map<String, Object>> qrLoginCode() {
        return ApiResponse.success(wechatService.createQrLoginCode());
    }

    /** web 轮询扫码登录状态：WAITING / CONFIRMED(+token) / NO_ORG / EXPIRED。 */
    @GetMapping("/qr/poll")
    public ApiResponse<java.util.Map<String, Object>> qrPoll(@RequestParam("ticket") String ticket,
                                                             HttpServletRequest httpRequest) {
        return ApiResponse.success(wechatService.pollQrLogin(ticket, IpUtil.clientIp(httpRequest)));
    }

    /** 小程序确认扫码登录：wx.login code + ticket；仅"已存在且已归属机构"的用户可确认。 */
    @PostMapping("/qr/confirm")
    public ApiResponse<java.util.Map<String, String>> qrConfirm(@Valid @RequestBody QrConfirmRequest request) {
        String result = wechatService.confirmQrLogin(request.getTicket(), request.getCode());
        java.util.Map<String, String> data = new java.util.LinkedHashMap<>();
        data.put("result", result);
        return ApiResponse.success(data);
    }

    public static class WechatLoginRequest {
        @NotBlank private String code;
        private String clientId = "mini";
        private String deviceId;
        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
        public String getClientId() { return clientId; }
        public void setClientId(String clientId) { this.clientId = clientId; }
        public String getDeviceId() { return deviceId; }
        public void setDeviceId(String deviceId) { this.deviceId = deviceId; }
    }

    public static class BindPhoneRequest {
        @NotBlank private String code;
        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
    }

    public static class QrLoginRequest {
        @NotBlank private String code;
        private String clientId = "web";
        private String deviceId;
        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
        public String getClientId() { return clientId; }
        public void setClientId(String clientId) { this.clientId = clientId; }
        public String getDeviceId() { return deviceId; }
        public void setDeviceId(String deviceId) { this.deviceId = deviceId; }
    }

    public static class QrConfirmRequest {
        @NotBlank private String ticket;
        @NotBlank private String code;
        public String getTicket() { return ticket; }
        public void setTicket(String ticket) { this.ticket = ticket; }
        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
    }
}
