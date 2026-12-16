package com.iot.platform.controller;

import com.iot.platform.common.ApiResponse;
import com.iot.platform.model.dto.EquipmentDtos;
import com.iot.platform.security.RequirePerm;
import com.iot.platform.service.equipment.EquipmentClassService;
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
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 装备类型字典接口：全局维护，不做机构过滤。 */
@RestController
@RequestMapping("/api/equipment-types")
public class EquipmentClassController {

    @Autowired
    private EquipmentClassService service;

    @GetMapping
    @RequirePerm({"production:equipment_type:page", "production:equipment_type:view",
            "iot:equipment:page", "iot:equipment:view"})
    public ApiResponse<?> list() {
        return ApiResponse.success(service.list());
    }

    @GetMapping("/{code}")
    @RequirePerm({"production:equipment_type:page", "production:equipment_type:view"})
    public ApiResponse<?> detail(@PathVariable String code) {
        return ApiResponse.success(service.detail(code));
    }

    @GetMapping("/{code}/members")
    @RequirePerm({"production:equipment_type:page", "production:equipment_type:view",
            "iot:equipment:page", "iot:equipment:view", "iot:equipment:edit"})
    public ApiResponse<?> members(@PathVariable String code) {
        EquipmentDtos.EquipmentTypeDetail detail = service.detail(code);
        return ApiResponse.success(Map.of("sensors", detail.getSensors(), "devices", detail.getDevices()));
    }

    @PostMapping
    @RequirePerm({"production:equipment_type:create"})
    public ApiResponse<?> create(@RequestBody EquipmentDtos.EquipmentTypeSaveRequest request,
                                 HttpServletRequest servletRequest) {
        String subject = (String) servletRequest.getAttribute("subject");
        return ApiResponse.success(service.create(request, subject));
    }

    @PutMapping("/{code}")
    @RequirePerm({"production:equipment_type:edit"})
    public ApiResponse<?> update(@PathVariable String code,
                                 @RequestBody EquipmentDtos.EquipmentTypeSaveRequest request) {
        return ApiResponse.success(service.update(code, request));
    }

    @DeleteMapping("/{code}")
    @RequirePerm({"production:equipment_type:delete"})
    public ApiResponse<?> delete(@PathVariable String code) {
        service.delete(code);
        return ApiResponse.success(null);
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
