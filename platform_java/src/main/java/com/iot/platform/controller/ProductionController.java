package com.iot.platform.controller;

import com.iot.platform.common.ApiResponse;
import com.iot.platform.common.ResultCode;
import com.iot.platform.model.DeviceCtrl;
import com.iot.platform.model.Gateway;
import com.iot.platform.model.Node;
import com.iot.platform.model.Sensor;
import com.iot.platform.security.RequirePerm;
import com.iot.platform.service.ProductionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Optional;

/**
 * 生产管理接口：设备生产入库（编号自动生成、不属于任何机构）、
 * 全量设备列表（含分配状态）、未分配设备查询、网关级联分配机构。
 *
 * <p>已分配到机构的设备在生产模块中锁定修改/删除（返回 403），
 * 其归属与属性调整应通过业务管理页面进行。</p>
 *
 * <p>鉴权口径：按菜单权限点判定（{@link RequirePerm}）。生产管理是平台级「生产设备池」视图，
 * 数据可见范围为平台全量，因此只校验「是否拥有生产管理权限点」，不再按机构过滤数据；
 * 写操作（新增/编辑/删除/分配机构）对拥有对应页面权限点的生产管理账号全部开放，
 * 动作级权限点（create/edit/delete/assign）作为等价的充分条件一并接受。</p>
 *
 * <p>平台级只读端点（节点/传感器/控制设备详情与历史、区域列表）供生产页面使用：
 * 物联网侧的同类接口按机构过滤，生产账号看不到别家机构数据，因此生产页面一律走本控制器的端点。</p>
 */
@RestController
@RequestMapping("/api/production")
public class ProductionController {

    @Autowired
    private ProductionService productionService;

    /* ---------- 设备列表（全量，含分配状态） ---------- */

    @GetMapping("/gateways")
    @RequirePerm({"production:gateway:page"})
    public ApiResponse<?> listGateways() {
        return ApiResponse.success(productionService.listAllGateways());
    }

    @GetMapping("/nodes")
    @RequirePerm({"production:node:page"})
    public ApiResponse<?> listNodes(@RequestParam(required = false) String gatewayCode) {
        return ApiResponse.success(productionService.listAllNodes(gatewayCode));
    }

    @GetMapping("/sensors")
    @RequirePerm({"production:sensor:page"})
    public ApiResponse<?> listSensors(@RequestParam(required = false) String nodeCode) {
        return ApiResponse.success(productionService.listAllSensors(nodeCode));
    }

    @GetMapping("/control-devices")
    @RequirePerm({"production:ctrldev:page"})
    public ApiResponse<?> listControlDevices(@RequestParam(required = false) String nodeCode) {
        return ApiResponse.success(productionService.listAllCtrls(nodeCode));
    }

    /* ---------- 平台级详情（生产视图为全量可见，不按机构过滤） ---------- */

    /** 节点详情。 */
    @GetMapping("/nodes/{id}")
    @RequirePerm({"production:node:page"})
    public ApiResponse<?> getNode(@PathVariable String id) {
        Optional<Node> node = productionService.findNode(id);
        if (node.isPresent()) {
            return ApiResponse.success(node.get());
        }
        return ApiResponse.fail(ResultCode.NOT_FOUND);
    }

    /** 传感器详情。 */
    @GetMapping("/sensors/{id}")
    @RequirePerm({"production:sensor:page"})
    public ApiResponse<?> getSensor(@PathVariable String id) {
        Optional<Sensor> sensor = productionService.findSensor(id);
        if (sensor.isPresent()) {
            return ApiResponse.success(sensor.get());
        }
        return ApiResponse.fail(ResultCode.NOT_FOUND);
    }

    /** 传感器历史曲线：时间范围缺省为最近 24 小时。 */
    @GetMapping("/sensors/{id}/history")
    @RequirePerm({"production:sensor:page", "production:sensor_data:page"})
    public ApiResponse<?> sensorHistory(@PathVariable String id,
                                        @RequestParam(required = false) Long from,
                                        @RequestParam(required = false) Long to) {
        Optional<Sensor> sensor = productionService.findSensor(id);
        if (!sensor.isPresent()) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        long end = to == null ? System.currentTimeMillis() : to;
        long start = from == null ? end - 24L * 60 * 60 * 1000 : from;
        return ApiResponse.success(productionService.sensorHistory(sensor.get().getSensorCode(), start, end));
    }

    /** 控制设备详情。 */
    @GetMapping("/control-devices/{id}")
    @RequirePerm({"production:ctrldev:page"})
    public ApiResponse<?> getControlDevice(@PathVariable String id) {
        Optional<DeviceCtrl> device = productionService.findCtrl(id);
        if (device.isPresent()) {
            return ApiResponse.success(device.get());
        }
        return ApiResponse.fail(ResultCode.NOT_FOUND);
    }

    /** 控制设备 -> 下发三元组（网关编码/节点编码/通道）。 */
    @GetMapping("/control-devices/{id}/gateway-entry")
    @RequirePerm({"production:ctrldev:page", "production:device_control:page"})
    public ApiResponse<?> controlDeviceGatewayEntry(@PathVariable String id) {
        Optional<DeviceCtrl> found = productionService.findCtrl(id);
        if (!found.isPresent()) {
            return ApiResponse.fail(ResultCode.NOT_FOUND);
        }
        try {
            return ApiResponse.success(productionService.gatewayEntryOf(found.get()));
        } catch (RuntimeException e) {
            return ApiResponse.fail(400, e.getMessage());
        }
    }

    /** 区域列表：生产视图为平台级全量，不按机构过滤。 */
    @GetMapping("/areas")
    @RequirePerm({"production:node:page", "production:sensor:page",
            "production:ctrldev:page", "production:device_control:page"})
    public ApiResponse<?> listAreas() {
        return ApiResponse.success(productionService.listAllAreas());
    }

    /**
     * 机构清单：平台级全量，用于「分配机构」下拉与归属机构展示。
     *
     * <p>admin-service 的 /api/admin/orgs 按角色名（SUPER_ADMIN/ORG_ADMIN）鉴权，
     * 生产管理账号不在其中；此处按生产权限点开放，避免分配机构功能不可用。</p>
     */
    @GetMapping("/orgs")
    @RequirePerm({"production:gateway:assign", "production:gateway:page",
            "production:node:page", "production:sensor:page", "production:ctrldev:page"})
    public ApiResponse<?> listOrgs() {
        return ApiResponse.success(productionService.listAllOrgs());
    }

    /* ---------- 未分配设备（归属下拉与分配候选） ---------- */

    @GetMapping("/gateways/unassigned")
    @RequirePerm({"production:gateway:page"})
    public ApiResponse<?> listUnassignedGateways() {
        return ApiResponse.success(productionService.listUnassignedGateways());
    }

    @GetMapping("/nodes/unassigned")
    @RequirePerm({"production:node:page"})
    public ApiResponse<?> listUnassignedNodes() {
        return ApiResponse.success(productionService.listUnassignedNodes());
    }

    /** 表单打开时展示的编号预览；用户可改成自定义编号。 */
    @GetMapping("/next-code")
    @RequirePerm({"production:gateway:page", "production:node:page",
            "production:sensor:page", "production:ctrldev:page"})
    public ApiResponse<?> nextCode(@RequestParam String kind,
                                   @RequestParam(required = false) Integer type,
                                   @RequestParam(required = false) String nodeCode,
                                   @RequestParam(required = false) String channel) {
        ProductionService.Kind k = ProductionService.Kind.valueOf(kind.toUpperCase());
        return ApiResponse.success(productionService.nextCode(k, type, nodeCode, channel));
    }

    /** 编号唯一性校验；id 为编辑时排除自身。 */
    @GetMapping("/check-code")
    @RequirePerm({"production:gateway:page", "production:node:page",
            "production:sensor:page", "production:ctrldev:page"})
    public ApiResponse<?> checkCode(@RequestParam String kind,
                                    @RequestParam String code,
                                    @RequestParam(required = false) String id) {
        ProductionService.Kind k = ProductionService.Kind.valueOf(kind.toUpperCase());
        return ApiResponse.success(productionService.codeAvailable(k, code, id));
    }

    @ExceptionHandler(ProductionService.DuplicateCodeException.class)
    public ApiResponse<?> duplicateCode(ProductionService.DuplicateCodeException e) {
        return ApiResponse.fail(409, e.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ApiResponse<?> badRequest(IllegalArgumentException e) {
        return ApiResponse.fail(400, e.getMessage());
    }

    /* ---------- 生产入库（编号自动生成，可手动修改） ---------- */

    @PostMapping("/gateways")
    @RequirePerm({"production:gateway:create", "production:gateway:page"})
    public ApiResponse<?> createGateway(@RequestBody Gateway src, HttpServletRequest request) {
        String subject = (String) request.getAttribute("subject");
        return ApiResponse.success(productionService.createGateway(src, subject));
    }

    @PostMapping("/nodes")
    @RequirePerm({"production:node:create", "production:node:page"})
    public ApiResponse<?> createNode(@RequestBody Node src, HttpServletRequest request) {
        String subject = (String) request.getAttribute("subject");
        return ApiResponse.success(productionService.createNode(src, subject));
    }

    @PostMapping("/sensors")
    @RequirePerm({"production:sensor:create", "production:sensor:page"})
    public ApiResponse<?> createSensor(@RequestBody Sensor src, HttpServletRequest request) {
        String subject = (String) request.getAttribute("subject");
        return ApiResponse.success(productionService.createSensor(src, subject));
    }

    @PostMapping("/control-devices")
    @RequirePerm({"production:ctrldev:create", "production:ctrldev:page"})
    public ApiResponse<?> createControlDevice(@RequestBody DeviceCtrl src, HttpServletRequest request) {
        String subject = (String) request.getAttribute("subject");
        return ApiResponse.success(productionService.createCtrl(src, subject));
    }

    /* ---------- 更新（仅未分配设备，已分配返回 403） ---------- */

    @PutMapping("/gateways/{id}")
    @RequirePerm({"production:gateway:edit", "production:gateway:page"})
    public ApiResponse<?> updateGateway(@PathVariable String id, @RequestBody Gateway patch) {
        try {
            return ApiResponse.success(productionService.updateGatewayIfUnassigned(id, patch));
        } catch (ProductionService.DeviceAssignedException e) {
            return ApiResponse.fail(403, e.getMessage());
        }
    }

    @PutMapping("/nodes/{id}")
    @RequirePerm({"production:node:edit", "production:node:page"})
    public ApiResponse<?> updateNode(@PathVariable String id, @RequestBody Node patch) {
        try {
            return ApiResponse.success(productionService.updateNodeIfUnassigned(id, patch));
        } catch (ProductionService.DeviceAssignedException e) {
            return ApiResponse.fail(403, e.getMessage());
        }
    }

    @PutMapping("/sensors/{id}")
    @RequirePerm({"production:sensor:edit", "production:sensor:page"})
    public ApiResponse<?> updateSensor(@PathVariable String id, @RequestBody Sensor patch) {
        try {
            return ApiResponse.success(productionService.updateSensorIfUnassigned(id, patch));
        } catch (ProductionService.DeviceAssignedException e) {
            return ApiResponse.fail(403, e.getMessage());
        }
    }

    @PutMapping("/control-devices/{id}")
    @RequirePerm({"production:ctrldev:edit", "production:ctrldev:page"})
    public ApiResponse<?> updateControlDevice(@PathVariable String id, @RequestBody DeviceCtrl patch) {
        try {
            return ApiResponse.success(productionService.updateCtrlIfUnassigned(id, patch));
        } catch (ProductionService.DeviceAssignedException e) {
            return ApiResponse.fail(403, e.getMessage());
        }
    }

    /* ---------- 删除（仅未分配设备，已分配返回 403） ---------- */

    @DeleteMapping("/gateways/{id}")
    @RequirePerm({"production:gateway:delete", "production:gateway:page"})
    public ApiResponse<?> deleteGateway(@PathVariable String id) {
        try {
            productionService.deleteGatewayIfUnassigned(id);
            return ApiResponse.success(null);
        } catch (ProductionService.DeviceAssignedException e) {
            return ApiResponse.fail(403, e.getMessage());
        }
    }

    @DeleteMapping("/nodes/{id}")
    @RequirePerm({"production:node:delete", "production:node:page"})
    public ApiResponse<?> deleteNode(@PathVariable String id) {
        try {
            productionService.deleteNodeIfUnassigned(id);
            return ApiResponse.success(null);
        } catch (ProductionService.DeviceAssignedException e) {
            return ApiResponse.fail(403, e.getMessage());
        }
    }

    @DeleteMapping("/sensors/{id}")
    @RequirePerm({"production:sensor:delete", "production:sensor:page"})
    public ApiResponse<?> deleteSensor(@PathVariable String id) {
        try {
            productionService.deleteSensorIfUnassigned(id);
            return ApiResponse.success(null);
        } catch (ProductionService.DeviceAssignedException e) {
            return ApiResponse.fail(403, e.getMessage());
        }
    }

    @DeleteMapping("/control-devices/{id}")
    @RequirePerm({"production:ctrldev:delete", "production:ctrldev:page"})
    public ApiResponse<?> deleteControlDevice(@PathVariable String id) {
        try {
            productionService.deleteCtrlIfUnassigned(id);
            return ApiResponse.success(null);
        } catch (ProductionService.DeviceAssignedException e) {
            return ApiResponse.fail(403, e.getMessage());
        }
    }

    /* ---------- 网关级联分配机构 ---------- */

    @PostMapping("/gateways/{id}/assign")
    @RequirePerm({"production:gateway:assign", "production:gateway:page"})
    public ApiResponse<?> assignGateway(@PathVariable String id,
                                        @RequestBody Map<String, String> body,
                                        HttpServletRequest request) {
        String subject = (String) request.getAttribute("subject");
        ProductionService.AssignResult result =
                productionService.assignGateway(id, body.get("orgCode"), subject);
        return ApiResponse.success(result);
    }

    /* ---------- 节点挂载网关（网关控制台） ---------- */

    /**
     * 绑定/解绑节点与网关：仅改写节点的 gatewayCode。
     *
     * <p>该操作服务于网关控制台的节点挂载，与「生产入库编辑」不同 ——
     * 不受「已分配机构锁定」约束，也不按机构过滤（网关配置本身即平台级操作）。</p>
     */
    @PutMapping("/nodes/{id}/binding")
    @RequirePerm({"production:node:edit", "gateway:config:config", "gateway:node:config"})
    public ApiResponse<?> bindNode(@PathVariable String id, @RequestBody Map<String, String> body) {
        try {
            return ApiResponse.success(productionService.bindNodeGateway(id, body.get("gatewayCode")));
        } catch (RuntimeException e) {
            return ApiResponse.fail(404, e.getMessage());
        }
    }
}
