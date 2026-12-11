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

    /** 设备列表：返回全量；可选 areaId 按安装区域过滤。 */
    @GetMapping
    public ApiResponse<?> list(@RequestParam(required = false) String areaId) {
        List<Gateway> devices = gatewayService.listByArea(areaId);
        devices.forEach(this::maskSecret);
        return ApiResponse.success(devices);
    }

    @GetMapping("/{id}")
    public ApiResponse<?> get(@PathVariable String id) {
        Optional<Gateway> d = gatewayService.get(id);
        if (d.isPresent()) {
            maskSecret(d.get());
            return ApiResponse.success(d.get());
        }
        return ApiResponse.fail(ResultCode.NOT_FOUND);
    }

    /** 更新网关认证预共享密钥；body 可为空（自动生成随机密钥）或 {"authSecret":"xxx"}。仅 ADMIN。 */
    @RequireRoles({"ADMIN"})
    @PutMapping("/{id}/secret")
    public ApiResponse<?> updateSecret(@PathVariable String id,
                                       @RequestBody(required = false) Map<String, String> body) {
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

    /** 从 JwtFilter 写入的 request 属性提取身份上下文。 */
    private ScopeContext scopeContext(HttpServletRequest request) {
        ScopeContext ctx = new ScopeContext();
        ctx.subject = (String) request.getAttribute("subject");
        ctx.orgCode = (String) request.getAttribute("org");
        return ctx;
    }

    private static class ScopeContext {
        private String subject;
        private String orgCode;
    }

    /** 新建设备，仅 ADMIN；归属绑定创建者与机构。 */
    @RequireRoles({"ADMIN"})
    @PostMapping
    public ApiResponse<?> create(@RequestBody Gateway d, HttpServletRequest request) {
        ScopeContext ctx = scopeContext(request);
        return ApiResponse.success(gatewayService.create(d, ctx.subject, ctx.orgCode));
    }

    /** 更新设备，仅 ADMIN。 */
    @RequireRoles({"ADMIN"})
    @PutMapping("/{id}")
    public ApiResponse<?> update(@PathVariable String id, @RequestBody Gateway d) {
        try {
            return ApiResponse.success(gatewayService.update(id, d));
        } catch (RuntimeException e) {
            return ApiResponse.fail(404, e.getMessage());
        }
    }

    /** 删除设备，仅 ADMIN。 */
    @RequireRoles({"ADMIN"})
    @DeleteMapping("/{id}")
    public ApiResponse<?> delete(@PathVariable String id) {
        gatewayService.delete(id);
        return ApiResponse.success(null);
    }

    /** 网关绑定二维码 PNG（内容为 H5 绑定页 URL），仅 ADMIN。 */
    @RequireRoles({"ADMIN"})
    @GetMapping(value = "/{id}/qrcode", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> qrcode(@PathVariable String id) {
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
        ScopeContext ctx = scopeContext(request);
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
