package com.iot.platform.controller;

import com.iot.platform.common.ApiResponse;
import com.iot.platform.model.ThirdDeviceMapping;
import com.iot.platform.model.ThirdEndpoint;
import com.iot.platform.model.ThirdControlMapping;
import com.iot.platform.model.ThirdMetricMapping;
import com.iot.platform.model.ThirdVendor;
import com.iot.platform.security.RequireRoles;
import com.iot.platform.service.thirdparty.ThirdPartyConfigService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 第三方厂商对接配置接口：厂商 / 接入点 / 设备映射 / 指标映射 / 控制映射。
 *
 * <p>读接口对所有登录用户开放（第三方设备在设备管理等页面正常展示时需要读取映射元数据）；
 * 写接口仅超管（@RequireRoles ADMIN，遗留角色已不存在，实际命中内置 SUPER_ADMIN），
 * 与「菜单管理/产品列表」同口径的超管专属配置。</p>
 */
@RestController
@RequestMapping("/api/thirdparty")
public class ThirdPartyController {

    private final ThirdPartyConfigService service;

    public ThirdPartyController(ThirdPartyConfigService service) {
        this.service = service;
    }

    // ---------------- vendor ----------------

    @GetMapping("/vendors")
    public ApiResponse<?> vendors(@RequestParam(required = false) String vendorCode,
                                  @RequestParam(required = false) Integer status) {
        return ApiResponse.success(service.listVendors(vendorCode, status));
    }

    @RequireRoles({"ADMIN"})
    @PostMapping("/vendors")
    public ApiResponse<?> createVendor(@RequestBody ThirdVendor vendor) {
        try {
            return ApiResponse.success(service.saveVendor(vendor));
        } catch (RuntimeException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    @RequireRoles({"ADMIN"})
    @PutMapping("/vendors")
    public ApiResponse<?> updateVendor(@RequestBody ThirdVendor vendor) {
        try {
            return ApiResponse.success(service.updateVendor(vendor));
        } catch (RuntimeException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    @RequireRoles({"ADMIN"})
    @DeleteMapping("/vendors/{id}")
    public ApiResponse<?> deleteVendor(@PathVariable String id) {
        try {
            service.deleteVendor(id);
            return ApiResponse.success(null);
        } catch (RuntimeException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    // ---------------- endpoint ----------------

    @GetMapping("/endpoints")
    public ApiResponse<?> endpoints(@RequestParam(required = false) String vendorCode,
                                    @RequestParam(required = false) String channelType) {
        return ApiResponse.success(service.listEndpoints(vendorCode, channelType));
    }

    @RequireRoles({"ADMIN"})
    @PostMapping("/endpoints")
    public ApiResponse<?> createEndpoint(@RequestBody ThirdEndpoint endpoint) {
        try {
            return ApiResponse.success(service.saveEndpoint(endpoint));
        } catch (RuntimeException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    @RequireRoles({"ADMIN"})
    @PutMapping("/endpoints")
    public ApiResponse<?> updateEndpoint(@RequestBody ThirdEndpoint endpoint) {
        try {
            return ApiResponse.success(service.updateEndpoint(endpoint));
        } catch (RuntimeException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    @RequireRoles({"ADMIN"})
    @DeleteMapping("/endpoints/{id}")
    public ApiResponse<?> deleteEndpoint(@PathVariable String id) {
        try {
            service.deleteEndpoint(id);
            return ApiResponse.success(null);
        } catch (RuntimeException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    // ---------------- device mapping ----------------

    @GetMapping("/device-mappings")
    public ApiResponse<?> deviceMappings(@RequestParam(required = false) String vendorCode,
                                         @RequestParam(required = false) String gatewayCode,
                                         @RequestParam(required = false) String deviceCategory) {
        return ApiResponse.success(service.listDeviceMappings(vendorCode, gatewayCode, deviceCategory));
    }

    @RequireRoles({"ADMIN"})
    @PostMapping("/device-mappings")
    public ApiResponse<?> createDeviceMapping(@RequestBody ThirdDeviceMapping mapping) {
        try {
            return ApiResponse.success(service.saveDeviceMapping(mapping));
        } catch (RuntimeException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    @RequireRoles({"ADMIN"})
    @PutMapping("/device-mappings")
    public ApiResponse<?> updateDeviceMapping(@RequestBody ThirdDeviceMapping mapping) {
        try {
            return ApiResponse.success(service.updateDeviceMapping(mapping));
        } catch (RuntimeException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    @RequireRoles({"ADMIN"})
    @DeleteMapping("/device-mappings/{id}")
    public ApiResponse<?> deleteDeviceMapping(@PathVariable String id) {
        try {
            service.deleteDeviceMapping(id);
            return ApiResponse.success(null);
        } catch (RuntimeException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    // ---------------- metric mapping ----------------

    @GetMapping("/metric-mappings")
    public ApiResponse<?> metricMappings(@RequestParam(required = false) String vendorCode,
                                         @RequestParam(required = false) String externalDeviceId) {
        return ApiResponse.success(service.listMetricMappings(vendorCode, externalDeviceId));
    }

    @RequireRoles({"ADMIN"})
    @PostMapping("/metric-mappings")
    public ApiResponse<?> createMetricMapping(@RequestBody ThirdMetricMapping mapping) {
        try {
            return ApiResponse.success(service.saveMetricMapping(mapping));
        } catch (RuntimeException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    @RequireRoles({"ADMIN"})
    @PutMapping("/metric-mappings")
    public ApiResponse<?> updateMetricMapping(@RequestBody ThirdMetricMapping mapping) {
        try {
            return ApiResponse.success(service.updateMetricMapping(mapping));
        } catch (RuntimeException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    @RequireRoles({"ADMIN"})
    @DeleteMapping("/metric-mappings/{id}")
    public ApiResponse<?> deleteMetricMapping(@PathVariable String id) {
        try {
            service.deleteMetricMapping(id);
            return ApiResponse.success(null);
        } catch (RuntimeException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    // ---------------- control mapping ----------------

    @GetMapping("/control-mappings")
    public ApiResponse<?> controlMappings(@RequestParam(required = false) String vendorCode,
                                          @RequestParam(required = false) String deviceCategory) {
        return ApiResponse.success(service.listControlMappings(vendorCode, deviceCategory));
    }

    @RequireRoles({"ADMIN"})
    @PostMapping("/control-mappings")
    public ApiResponse<?> createControlMapping(@RequestBody ThirdControlMapping mapping) {
        try {
            return ApiResponse.success(service.saveControlMapping(mapping));
        } catch (RuntimeException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    @RequireRoles({"ADMIN"})
    @PutMapping("/control-mappings")
    public ApiResponse<?> updateControlMapping(@RequestBody ThirdControlMapping mapping) {
        try {
            return ApiResponse.success(service.updateControlMapping(mapping));
        } catch (RuntimeException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    @RequireRoles({"ADMIN"})
    @DeleteMapping("/control-mappings/{id}")
    public ApiResponse<?> deleteControlMapping(@PathVariable String id) {
        try {
            service.deleteControlMapping(id);
            return ApiResponse.success(null);
        } catch (RuntimeException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }
}
