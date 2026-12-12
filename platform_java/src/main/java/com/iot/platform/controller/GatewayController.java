package com.iot.platform.controller;

import com.iot.platform.common.ApiResponse;
import com.iot.platform.common.ResultCode;
import com.iot.platform.model.Gateway;
import com.iot.platform.model.GatewayBindLog;
import com.iot.platform.security.RequireRoles;
import com.iot.platform.service.gateway.GatewayBindService;
import com.iot.platform.service.gateway.GatewayService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/gateway")
public class GatewayController {

    @Autowired
    private GatewayService gatewayService;

    @Autowired
    private GatewayBindService gatewayBindService;

    /** 设备列表：超级管理员返回全量，机构用户仅见本机构及下级机构；可选 areaId 按安装区域过滤。 */
    @GetMapping
    public ApiResponse<?> list(@RequestParam(required = false) String areaId, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        List<Gateway> devices = gatewayService.listByAreaAndOrg(areaId, ctx.orgPrefix());
        devices.forEach(this::maskSecret);
        return ApiResponse.success(devices);
    }

    @GetMapping("/{id}")
    public ApiResponse<?> get(@PathVariable String id, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        Optional<Gateway> d = gatewayService.get(id);
        if (d.isPresent() && ctx.canAccess(d.get().getOrgCode())) {
            maskSecret(d.get());
            return ApiResponse.success(d.get());
        }
        return ApiResponse.fail(ResultCode.NOT_FOUND);
    }

    /** 更新网关认证预共享密钥；body 可为空（自动生成随机密钥）或 {"authSecret":"xxx"}。仅 ADMIN。 */
    @RequireRoles({"ADMIN"})
    @PutMapping("/{id}/secret")
    public ApiResponse<?> updateSecret(@PathVariable String id,
                                       @RequestBody(required = false) Map<String, String> body,
                                       HttpServletRequest request) {
        if (!canAccess(id, request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        try {
            String secret = body == null ? null : body.get("authSecret");
            return ApiResponse.success(gatewayService.updateSecret(id, secret));
        } catch (RuntimeException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    private void maskSecret(Gateway d) {
        if (d.getAuthSecret() != null && !d.getAuthSecret().isEmpty()) {
            d.setAuthSecret(GatewayService.SECRET_MASK);
        }
    }

    /** 归属校验：网关不存在或不属于可见机构范围时按不可见处理。 */
    private boolean canAccess(String id, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        return gatewayService.get(id).map(g -> ctx.canAccess(g.getOrgCode())).orElse(false);
    }

    /** 新建设备，仅 ADMIN；归属绑定创建者与机构。 */
    @RequireRoles({"ADMIN"})
    @PostMapping
    public ApiResponse<?> create(@RequestBody Gateway d, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        return ApiResponse.success(gatewayService.create(d, ctx.subject, ctx.orgCode));
    }

    /** 更新设备，仅 ADMIN。 */
    @RequireRoles({"ADMIN"})
    @PutMapping("/{id}")
    public ApiResponse<?> update(@PathVariable String id, @RequestBody Gateway d, HttpServletRequest request) {
        if (!canAccess(id, request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        try {
            return ApiResponse.success(gatewayService.update(id, d));
        } catch (RuntimeException e) {
            return ApiResponse.fail(404, e.getMessage());
        }
    }

    /** 删除设备，仅 ADMIN。 */
    @RequireRoles({"ADMIN"})
    @DeleteMapping("/{id}")
    public ApiResponse<?> delete(@PathVariable String id, HttpServletRequest request) {
        if (!canAccess(id, request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        gatewayService.delete(id);
        return ApiResponse.success(null);
    }

    /** 网关绑定二维码 PNG（内容为 H5 绑定页 URL），仅 ADMIN。 */
    @RequireRoles({"ADMIN"})
    @GetMapping(value = "/{id}/qrcode", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> qrcode(@PathVariable String id, HttpServletRequest request) {
        if (!canAccess(id, request)) {
            return ResponseEntity.notFound().build();
        }
        try {
            return ResponseEntity.ok()
                    .contentType(MediaType.IMAGE_PNG)
                    .body(gatewayService.generateQrCode(id));
        } catch (RuntimeException e) {
            return ResponseEntity.badRequest()
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(("{\"code\":400,\"message\":\"" + e.getMessage().replace("\"", "'") + "\"}")
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    /**
     * 扫码绑定：把未绑定网关绑定到当前登录用户所属机构（JWT org claim），并记录绑定事件。
     * 并发绑定由条件更新保证：仅首个请求生效，其余返回 409。
     */
    @PostMapping("/{code}/bind")
    public ApiResponse<?> bindByCode(@PathVariable String code, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        if (ctx.orgCode == null || ctx.orgCode.isEmpty()) {
            return ApiResponse.fail(403, "account has no org binding");
        }
        try {
            Gateway gateway = gatewayBindService.bind(code, ctx.orgCode,
                    GatewayBindLog.OPERATOR_USER, ctx.subject);
            maskSecret(gateway);
            return ApiResponse.success(gateway);
        } catch (IllegalArgumentException e) {
            return ApiResponse.fail(400, e.getMessage());
        } catch (IllegalStateException e) {
            return ApiResponse.fail(409, e.getMessage());
        }
    }
}
