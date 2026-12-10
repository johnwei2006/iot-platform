package com.iot.auth.internal;

import com.iot.api.auth.ApiResponse;
import com.iot.auth.session.SessionRegistryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 内部会话管理 API（/internal/sessions/**，经 InternalAuthFilter HMAC 鉴权）。 */
@RestController
@RequestMapping("/internal/sessions")
public class InternalSessionController {

    private final SessionRegistryService sessionRegistry;

    @Autowired
    public InternalSessionController(SessionRegistryService sessionRegistry) {
        this.sessionRegistry = sessionRegistry;
    }

    /** 撤销单个 JWT 会话（按 jti），不影响同账号其它设备。 */
    @PostMapping("/{jti}/revoke")
    public ApiResponse<Void> revoke(@PathVariable String jti) {
        sessionRegistry.revoke(jti, "ADMIN_SESSION_REVOKE");
        return ApiResponse.success(null);
    }

    /** 导航埋点更新会话最近操作时间。 */
    @PostMapping("/{jti}/touch")
    public ApiResponse<Void> touch(@PathVariable String jti) {
        sessionRegistry.touch(jti);
        return ApiResponse.success(null);
    }
}
