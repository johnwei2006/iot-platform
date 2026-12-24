package com.iot.platform.controller;

import com.iot.platform.common.ApiResponse;
import com.iot.platform.common.ResultCode;
import com.iot.platform.model.Equipment;
import com.iot.platform.model.dto.EquipmentDtos;
import com.iot.platform.security.RequirePerm;
import com.iot.platform.service.equipment.EquipmentService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 装备实例接口：按机构隔离，成员从装备类型创建并可持续编辑。 */
@RestController
@RequestMapping("/api/equipments")
public class EquipmentController {

    @Autowired
    private EquipmentService service;

    @GetMapping
    @RequirePerm({"production:equipment:page", "iot:equipment:page"})
    public ApiResponse<?> list(HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        return ApiResponse.success(service.list(ctx.orgPrefix()));
    }

    @GetMapping("/next-code")
    @RequirePerm({"production:equipment:create"})
    public ApiResponse<?> nextCode(@RequestParam String classCode) {
        return ApiResponse.success(service.nextCode(classCode));
    }

    @GetMapping("/available-members")
    @RequirePerm({"production:equipment:page", "iot:equipment:page", "iot:equipment:edit"})
    public ApiResponse<?> availableMembers(@RequestParam String classCode,
                                           @RequestParam String partClassCode,
                                           HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        return ApiResponse.success(service.availableMembers(classCode, partClassCode, ctx.orgPrefix()));
    }

    @GetMapping("/{id}")
    @RequirePerm({"production:equipment:page", "production:equipment:view",
            "iot:equipment:page", "iot:equipment:view"})
    public ApiResponse<?> detail(@PathVariable String id, HttpServletRequest request) {
        if (!canAccess(id, request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        return ApiResponse.success(service.detail(id));
    }

    @PostMapping
    @RequirePerm({"production:equipment:create"})
    public ApiResponse<?> create(@RequestBody EquipmentDtos.EquipmentSaveRequest request,
                                 HttpServletRequest servletRequest) {
        ScopeContexts ctx = ScopeContexts.of(servletRequest);
        return ApiResponse.success(service.create(request, ctx.subject, ctx.orgCode,
                ctx.orgPrefix(), ctx.isSuperAdmin()));
    }

    @PutMapping("/{id}")
    @RequirePerm({"production:equipment:edit", "iot:equipment:edit"})
    public ApiResponse<?> update(@PathVariable String id,
                                 @RequestBody EquipmentDtos.EquipmentSaveRequest request,
                                 HttpServletRequest servletRequest) {
        if (!canAccess(id, servletRequest)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        ScopeContexts ctx = ScopeContexts.of(servletRequest);
        return ApiResponse.success(service.update(id, request, ctx.subject, ctx.orgCode,
                ctx.orgPrefix(), ctx.isSuperAdmin()));
    }

    @DeleteMapping("/{id}")
    @RequirePerm({"production:equipment:delete"})
    public ApiResponse<?> delete(@PathVariable String id, HttpServletRequest request) {
        if (!canAccess(id, request)) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        service.delete(id);
        return ApiResponse.success(null);
    }

    private boolean canAccess(String id, HttpServletRequest request) {
        ScopeContexts ctx = ScopeContexts.of(request);
        try {
            Equipment equipment = service.getRaw(id);
            return ctx.canAccess(equipment.getOrgCode());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ApiResponse<?> badRequest(IllegalArgumentException e) {
        return ApiResponse.fail(400, e.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    public ApiResponse<?> conflict(IllegalStateException e) {
        return ApiResponse.fail(409, e.getMessage());
    }
}
