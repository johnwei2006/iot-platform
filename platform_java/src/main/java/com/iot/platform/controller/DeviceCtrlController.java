package com.iot.platform.controller;

import com.iot.platform.common.ApiResponse;
import com.iot.platform.common.ResultCode;
import com.iot.platform.model.DeviceCtrl;
import com.iot.platform.security.RequireRoles;
import com.iot.platform.service.device.DeviceCtrlService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Optional;

/** 控制设备管理接口：第三层受控实体，挂在节点下。 */
@RestController
@RequestMapping("/api/control-devices")
public class DeviceCtrlController {

    @Autowired
    private DeviceCtrlService deviceCtrlService;

    /** 控制设备列表：超级管理员返回全量，机构用户仅见本机构及下级机构；可选 nodeCode、areaId 过滤。 */
    @GetMapping
    public ApiResponse<?> list(@RequestParam(required = false) String nodeCode,
                               @RequestParam(required = false) String areaId,
                               HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        List<DeviceCtrl> devices = deviceCtrlService.listByAreaAndOrg(areaId, ctx.orgPrefix());
        if (nodeCode != null && !nodeCode.isEmpty()) {
            devices = devices.stream().filter(d -> nodeCode.equals(d.getNodeCode())).toList();
        }
        return ApiResponse.success(devices);
    }

    @GetMapping("/{id}")
    public ApiResponse<?> get(@PathVariable String id, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        Optional<DeviceCtrl> d = deviceCtrlService.get(id);
        if (d.isPresent() && ctx.canAccess(d.get().getOrgCode())) {
            return ApiResponse.success(d.get());
        }
        return ApiResponse.fail(ResultCode.NOT_FOUND);
    }

    /** 新建控制设备，仅 ADMIN。 */
    @RequireRoles({"ADMIN"})
    @PostMapping
    public ApiResponse<?> create(@RequestBody DeviceCtrl d, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        return ApiResponse.success(deviceCtrlService.create(d, ctx.subject, ctx.orgCode));
    }

    /** 更新控制设备，仅 ADMIN。 */
    @RequireRoles({"ADMIN"})
    @PutMapping("/{id}")
    public ApiResponse<?> update(@PathVariable String id, @RequestBody DeviceCtrl d, HttpServletRequest request) {
        if (!canAccess(id, request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        try {
            return ApiResponse.success(deviceCtrlService.update(id, d));
        } catch (RuntimeException e) {
            return ApiResponse.fail(404, e.getMessage());
        }
    }

    /** 删除控制设备（逻辑删除），仅 ADMIN。 */
    @RequireRoles({"ADMIN"})
    @DeleteMapping("/{id}")
    public ApiResponse<?> delete(@PathVariable String id, HttpServletRequest request) {
        if (!canAccess(id, request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        deviceCtrlService.delete(id);
        return ApiResponse.success(null);
    }

    /** 控制设备 -> 下发三元组（GatewayEntry）：deviceId=网关编码, nodeId=节点编码, channel。 */
    @GetMapping("/{id}/gateway-entry")
    public ApiResponse<?> gatewayEntry(@PathVariable String id, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        Optional<DeviceCtrl> found = deviceCtrlService.get(id);
        if (!found.isPresent() || !ctx.canAccess(found.get().getOrgCode())) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        try {
            return ApiResponse.success(deviceCtrlService.toGatewayEntry(found.get()));
        } catch (RuntimeException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    /** 归属校验：控制设备不存在或不属于可见机构范围时按不可见处理。 */
    private boolean canAccess(String id, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        return deviceCtrlService.get(id).map(d -> ctx.canAccess(d.getOrgCode())).orElse(false);
    }
}
