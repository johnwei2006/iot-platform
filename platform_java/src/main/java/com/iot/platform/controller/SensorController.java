package com.iot.platform.controller;

import com.iot.platform.common.ApiResponse;
import com.iot.platform.common.ResultCode;
import com.iot.platform.model.Sensor;
import com.iot.platform.security.RequireRoles;
import com.iot.platform.service.sensor.SensorService;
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

/** 传感器管理接口：第三层采集实体，挂在节点下。 */
@RestController
@RequestMapping("/api/sensors")
public class SensorController {

    @Autowired
    private SensorService sensorService;

    /** 传感器列表：超级管理员返回全量，机构用户仅见本机构及下级机构；可选 nodeCode、areaId 过滤。 */
    @GetMapping
    public ApiResponse<?> list(@RequestParam(required = false) String nodeCode,
                               @RequestParam(required = false) String areaId,
                               HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        List<Sensor> sensors = sensorService.listByAreaAndOrg(areaId, ctx.orgPrefix());
        if (nodeCode != null && !nodeCode.isEmpty()) {
            sensors = sensors.stream().filter(s -> nodeCode.equals(s.getNodeCode())).toList();
        }
        return ApiResponse.success(sensors);
    }

    @GetMapping("/{id}")
    public ApiResponse<?> get(@PathVariable String id, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        Optional<Sensor> s = sensorService.get(id);
        if (s.isPresent() && ctx.canAccess(s.get().getOrgCode())) {
            return ApiResponse.success(s.get());
        }
        return ApiResponse.fail(ResultCode.NOT_FOUND);
    }

    /** 传感器历史曲线：时间范围缺省为最近 24 小时。 */
    @GetMapping("/{id}/history")
    public ApiResponse<?> history(@PathVariable String id,
                                  @RequestParam(required = false) Long from,
                                  @RequestParam(required = false) Long to,
                                  HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        Optional<Sensor> sensor = sensorService.get(id);
        if (!sensor.isPresent() || !ctx.canAccess(sensor.get().getOrgCode())) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        long end = to == null ? System.currentTimeMillis() : to;
        long start = from == null ? end - 24L * 60 * 60 * 1000 : from;
        return ApiResponse.success(sensorService.history(sensor.get().getSensorCode(), start, end));
    }

    /** 传感器历史分页：表格按页加载，默认每页 20 条。 */
    @GetMapping("/{id}/history/page")
    public ApiResponse<?> historyPage(@PathVariable String id,
                                      @RequestParam(required = false) Long from,
                                      @RequestParam(required = false) Long to,
                                      @RequestParam(defaultValue = "1") int page,
                                      @RequestParam(defaultValue = "20") int size,
                                      HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        Optional<Sensor> sensor = sensorService.get(id);
        if (!sensor.isPresent() || !ctx.canAccess(sensor.get().getOrgCode())) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        long end = to == null ? System.currentTimeMillis() : to;
        long start = from == null ? end - 24L * 60 * 60 * 1000 : from;
        return ApiResponse.success(sensorService.historyPage(
                sensor.get().getSensorCode(), start, end, page, size));
    }

    /** 新建传感器，仅 ADMIN。 */
    @RequireRoles({"ADMIN"})
    @PostMapping
    public ApiResponse<?> create(@RequestBody Sensor s, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        return ApiResponse.success(sensorService.create(s, ctx.subject, ctx.orgCode));
    }

    /** 更新传感器，仅 ADMIN。 */
    @RequireRoles({"ADMIN"})
    @PutMapping("/{id}")
    public ApiResponse<?> update(@PathVariable String id, @RequestBody Sensor s, HttpServletRequest request) {
        if (!canAccess(id, request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        try {
            return ApiResponse.success(sensorService.update(id, s));
        } catch (RuntimeException e) {
            return ApiResponse.fail(404, e.getMessage());
        }
    }

    /** 删除传感器（逻辑删除），仅 ADMIN。 */
    @RequireRoles({"ADMIN"})
    @DeleteMapping("/{id}")
    public ApiResponse<?> delete(@PathVariable String id, HttpServletRequest request) {
        if (!canAccess(id, request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        sensorService.delete(id);
        return ApiResponse.success(null);
    }

    /** 归属校验：传感器不存在或不属于可见机构范围时按不可见处理。 */
    private boolean canAccess(String id, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        return sensorService.get(id).map(s -> ctx.canAccess(s.getOrgCode())).orElse(false);
    }
}
