package com.iot.platform.controller;

import com.iot.platform.common.ApiResponse;
import com.iot.platform.common.ResultCode;
import com.iot.platform.model.Area;
import com.iot.platform.security.RequireRoles;
import com.iot.platform.service.AreaReferenceService;
import com.iot.platform.service.AreaService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Optional;

/** 区域管理接口。 */
@RestController
@RequestMapping("/api/areas")
public class AreaController {

    @Autowired
    private AreaService service;

    @Autowired
    private AreaReferenceService referenceService;

    /** 区域列表：超级管理员返回全量，机构用户仅见本机构及下级机构。 */
    @GetMapping
    public ApiResponse<?> list(HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        return ApiResponse.success(service.listByOrg(ctx.orgPrefix()));
    }

    @GetMapping("/{id}")
    public ApiResponse<?> get(@PathVariable String id, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        Optional<Area> area = service.get(id);
        if (!area.isPresent() || !ctx.canAccess(area.get().getOrgCode())) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        return ApiResponse.success(area.get());
    }

    /**
     * 新建区域：平台超管可指定归属机构；机构管理员一律归属本人机构
     * （请求体里的 orgCode 会被忽略，避免越权在其它机构下建区域）。
     */
    @RequireRoles({"ADMIN", "ORG_ADMIN"})
    @PostMapping
    public ApiResponse<?> create(@RequestBody Area area, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        if (!ctx.isSuperAdmin()) {
            area.setOrgCode(ctx.orgCode);
        }
        return ApiResponse.success(service.create(area, ctx.subject, ctx.orgCode));
    }

    @RequireRoles({"ADMIN", "ORG_ADMIN"})
    @PutMapping("/{id}")
    public ApiResponse<?> update(@PathVariable String id, @RequestBody Area patch, HttpServletRequest request) {
        if (!canAccess(id, request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        try {
            return ApiResponse.success(service.update(id, patch));
        } catch (RuntimeException e) {
            return ApiResponse.fail(404, e.getMessage());
        }
    }

    /** 区域引用统计：返回四类实体引用数量，供前端联动面板与删除提示使用。 */
    @GetMapping("/{id}/refs")
    public ApiResponse<?> refs(@PathVariable String id, HttpServletRequest request) {
        if (!canAccess(id, request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        return ApiResponse.success(referenceService.countByArea(id));
    }

    @RequireRoles({"ADMIN", "ORG_ADMIN"})
    @DeleteMapping("/{id}")
    public ApiResponse<?> delete(@PathVariable String id, HttpServletRequest request) {
        if (!canAccess(id, request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        Map<String, Long> counts = referenceService.countByArea(id);
        long total = counts.getOrDefault("total", 0L);
        if (total > 0) {
            return ApiResponse.fail(409, "区域已被引用（" + referenceService.describe(counts)
                    + "），请先解除关联后再删除");
        }
        service.delete(id);
        return ApiResponse.success(null);
    }

    /** 归属校验：区域不存在或不属于可见机构范围时按不可见处理。 */
    private boolean canAccess(String id, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        return service.get(id).map(a -> ctx.canAccess(a.getOrgCode())).orElse(false);
    }
}
