package com.iot.api.auth;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;
import java.util.Map;

/**
 * Feign contract for auth-service internal endpoints (/internal/users).
 * Requires HMAC headers supplied by {@link InternalHmacRequestInterceptor}.
 */
@FeignClient(name = "auth-service-internal", url = "${auth.service.base-url:http://localhost:8083}",
        configuration = InternalHmacRequestInterceptor.class)
public interface AuthInternalFeignClient {

    @GetMapping("/internal/users")
    ApiResponse<List<UserSummary>> listUsers();

    /** 按 openid 查用户摘要（微信扫码开通编排）；不存在时 data=null。 */
    @GetMapping("/internal/users/by-openid")
    ApiResponse<UserSummary> findUserByOpenid(@RequestParam("openid") String openid);

    @PostMapping("/internal/users")
    ApiResponse<UserSummary> createUser(@RequestBody Map<String, Object> body);

    /** 物理删除用户并撤销全部会话。 */
    @DeleteMapping("/internal/users/{id}")
    ApiResponse<Void> deleteUser(@PathVariable("id") String id);

    @PutMapping("/internal/users/{id}")
    ApiResponse<UserSummary> updateUser(@PathVariable("id") String id, @RequestBody Map<String, Object> body);

    @PostMapping("/internal/users/{id}/password")
    ApiResponse<UserSummary> resetPassword(@PathVariable("id") String id, @RequestBody Map<String, Object> body);

    @PostMapping("/internal/users/{id}/identity")
    ApiResponse<UserSummary> syncIdentity(@PathVariable("id") String id, @RequestBody Map<String, Object> body);

    /** 递增用户 tokenVersion，废除该账号全部 JWT/刷新令牌。 */
    @PostMapping("/internal/users/{id}/revoke")
    ApiResponse<Void> revoke(@PathVariable("id") String id);

    /** 撤销单个 JWT 会话（jti）。 */
    @PostMapping("/internal/sessions/{jti}/revoke")
    ApiResponse<Void> revokeSession(@PathVariable("jti") String jti);

    /** 更新会话最近操作时间。 */
    @PostMapping("/internal/sessions/{jti}/touch")
    ApiResponse<Void> touchSession(@PathVariable("jti") String jti);

    /** 开放平台网站应用授权 code 换 openid/unionid（AppSecret 只在 auth-service 持有）。 */
    @PostMapping("/internal/wechat/openid-resolve")
    ApiResponse<WechatOpenIdentity> resolveWechatOpenid(@RequestBody Map<String, Object> body);

    /** 小程序 wx.login code 换 openid/unionid（jscode2session，网关扫码绑定编排用）。 */
    @PostMapping("/internal/wechat/mini-openid-resolve")
    ApiResponse<WechatOpenIdentity> resolveMiniOpenid(@RequestBody Map<String, Object> body);

    /** getwxacodeunlimit 生成自定义 scene 的小程序码（如 g=网关编码）；返回 {imageBase64}。 */
    @PostMapping("/internal/wechat/wxa-qrcode")
    ApiResponse<Map<String, Object>> generateWxaQrCode(@RequestBody Map<String, Object> body);
}
