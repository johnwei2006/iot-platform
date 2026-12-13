package com.iot.platform.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.common.ApiResponse;
import com.iot.platform.model.GatewayCommandLog;
import com.iot.platform.model.GatewayTask;
import com.iot.platform.security.RequirePerm;
import com.iot.platform.service.gateway.GatewayConfigDownlinkService;
import com.iot.platform.service.gateway.GatewayConfigService;
import com.iot.platform.service.gateway.GatewayTaskService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 网关配置与任务入口：配置记录、14 个下行配置协议、本地任务管理。
 *
 * <p>鉴权口径：类级 {@link RequirePerm} 作为「进入网关控制台」的门槛；
 * 下发类接口为写操作，方法级注解收窄到对应页面的「下发配置」动作权限点，
 * 并额外接受生产侧的生产网关/节点/设备控制权限点，使生产管理账号可直接在生产模块内下发。</p>
 *
 * <p>这些接口原先完全无鉴权，任何登录用户都能向任意网关下发配置与任务，本次一并补上权限点校验。</p>
 */
@RestController
@RequestMapping("/api/gateway-config")
@RequirePerm({
        "gateway:info:page", "gateway:info:view",
        "gateway:config:page", "gateway:config:view",
        "gateway:node:page", "gateway:node:view",
        "gateway:task:page", "gateway:task:view",
        "production:gateway:page", "production:gateway:view",
        "production:node:page",
        "production:device_control:page",
        "iot:control:page"})
public class GatewayConfigController {

    private final GatewayConfigService configService;
    private final GatewayConfigDownlinkService downlinkService;
    private final GatewayTaskService taskService;
    private final ObjectMapper mapper = new ObjectMapper();

    public GatewayConfigController(GatewayConfigService configService,
                                   GatewayConfigDownlinkService downlinkService,
                                   GatewayTaskService taskService) {
        this.configService = configService;
        this.downlinkService = downlinkService;
        this.taskService = taskService;
    }

    @GetMapping("/configs")
    public ApiResponse<?> configs(@RequestParam(required = false) String gatewayCode,
                                  @RequestParam(defaultValue = "100") int limit) {
        return ApiResponse.success(configService.list(gatewayCode, limit));
    }

    /** 保存待下发配置（每个网关最多一条未下发或下发失败记录）。 */
    @PostMapping("/configs")
    @RequirePerm({"gateway:config:config", "gateway:config:page"})
    public ApiResponse<?> saveConfig(@RequestBody Map<String, Object> body) {
        String gatewayCode = str(body, "gatewayCode");
        Map<String, Object> decoded = new LinkedHashMap<>(body);
        decoded.remove("gatewayCode");
        return ApiResponse.success(configService.savePending(gatewayCode, decoded));
    }

    @PostMapping("/query")
    @RequirePerm({"gateway:config:config", "gateway:config:page", "production:gateway:config"})
    public ApiResponse<?> queryConfig(@RequestBody Map<String, Object> body) {
        return send(body, ServiceType.GATEWAY_CONFIG_QUERY, "CONFIG_QUERY");
    }

    /** 0x05 网关信息查询：空报文下发，等待网关 0x06 上报回显 eventId。 */
    @PostMapping("/info/query")
    @RequirePerm({"gateway:info:config", "gateway:info:page", "production:gateway:config"})
    public ApiResponse<?> queryInfo(@RequestBody Map<String, Object> body) {
        return send(body, ServiceType.GATEWAY_INFO_QUERY, "INFO_QUERY");
    }

    @PostMapping("/radio")
    @RequirePerm({"gateway:config:config", "gateway:config:page", "production:gateway:config"})
    public ApiResponse<?> configRadio(@RequestBody Map<String, Object> body) {
        return send(body, ServiceType.GATEWAY_CONFIG, "RADIO");
    }

    @PostMapping("/node/query")
    @RequirePerm({"gateway:config:config", "gateway:config:page", "gateway:node:config",
            "gateway:node:page", "production:node:page", "production:gateway:config"})
    public ApiResponse<?> queryNode(@RequestBody Map<String, Object> body) {
        return send(body, ServiceType.GATEWAY_CONFIG_NODE_QUERY, "NODE_QUERY");
    }

    @PostMapping("/node")
    @RequirePerm({"gateway:config:config", "gateway:config:page", "gateway:node:config",
            "gateway:node:page", "production:node:page", "production:gateway:config"})
    public ApiResponse<?> configNode(@RequestBody Map<String, Object> body) {
        return send(body, ServiceType.GATEWAY_CONFIG_NODE, "NODE");
    }

    @PostMapping("/sensor/query")
    @RequirePerm({"gateway:config:config", "gateway:config:page",
            "production:node:page", "production:gateway:config"})
    public ApiResponse<?> querySensor(@RequestBody Map<String, Object> body) {
        return send(body, ServiceType.GATEWAY_CONFIG_SENSOR_QUERY, "SENSOR_QUERY");
    }

    @PostMapping("/sensor")
    @RequirePerm({"gateway:config:config", "gateway:config:page",
            "production:node:page", "production:gateway:config"})
    public ApiResponse<?> configSensor(@RequestBody Map<String, Object> body) {
        return send(body, ServiceType.GATEWAY_CONFIG_SENSOR, "SENSOR");
    }

    @PostMapping("/device/query")
    @RequirePerm({"gateway:config:config", "gateway:config:page",
            "production:node:page", "production:gateway:config"})
    public ApiResponse<?> queryDevice(@RequestBody Map<String, Object> body) {
        return send(body, ServiceType.GATEWAY_CONFIG_DEVICE_QUERY, "DEVICE_QUERY");
    }

    @PostMapping("/device")
    @RequirePerm({"gateway:config:config", "gateway:config:page",
            "production:node:page", "production:gateway:config"})
    public ApiResponse<?> configDevice(@RequestBody Map<String, Object> body) {
        return send(body, ServiceType.GATEWAY_CONFIG_DEVICE, "DEVICE");
    }

    @PostMapping("/sensor-data-upload-notice")
    @RequirePerm({"gateway:config:config", "gateway:config:page"})
    public ApiResponse<?> sensorDataUploadNotice(@RequestBody Map<String, Object> body) {
        return send(body, ServiceType.GATEWAY_SENSOR_DATA_UPLOAD_NOTICE, "SENSOR_UPLOAD_NOTICE");
    }

    @PostMapping("/device-control")
    @RequirePerm({"production:device_control:issue", "production:device_control:page",
            "iot:control:issue", "gateway:config:config", "gateway:config:page"})
    public ApiResponse<?> deviceControl(@RequestBody Map<String, Object> body) {
        return send(body, ServiceType.GATEWAY_DEVICE_CONTROL, "DEVICE_CONTROL");
    }

    /** 0x1D 网关设备状态查询（携带 nodeId）：网关 0x1A 上报回传设备状态（含 status/value）。 */
    @PostMapping("/device-status/query")
    @RequirePerm({"production:device_control:page", "production:device_control:issue",
            "iot:control:page", "iot:control:issue", "gateway:config:config", "gateway:config:page"})
    public ApiResponse<?> queryDeviceStatus(@RequestBody Map<String, Object> body) {
        return send(body, ServiceType.GATEWAY_DEVICE_STATUS_QUERY, "DEVICE_STATUS_QUERY");
    }

    @PostMapping("/device-control/batch")
    @RequirePerm({"production:device_control:issue", "production:device_control:page",
            "iot:control:issue", "gateway:config:config", "gateway:config:page"})
    public ApiResponse<?> deviceControlBatch(@RequestBody Map<String, Object> body) {
        return send(body, ServiceType.GATEWAY_DEVICE_CONTROL_BATCH, "DEVICE_CONTROL_BATCH");
    }

    @PostMapping("/task/query")
    @RequirePerm({"gateway:task:config", "gateway:task:page"})
    public ApiResponse<?> queryTask(@RequestBody Map<String, Object> body) {
        return send(body, ServiceType.GATEWAY_CONFIG_TASK_QUERY, "TASK_QUERY");
    }

    @PostMapping("/task")
    @RequirePerm({"gateway:task:config", "gateway:task:page"})
    public ApiResponse<?> configTask(@RequestBody Map<String, Object> body) {
        return send(body, ServiceType.GATEWAY_CONFIG_TASK, "TASK");
    }

    /** 0x5B 网关升级指令下发：等待网关 0x5C 按同一 eventId 回传升级状态。 */
    @PostMapping("/upgrade")
    @RequirePerm({"gateway:config:config", "gateway:config:page"})
    public ApiResponse<?> upgrade(@RequestBody Map<String, Object> body) {
        return send(body, ServiceType.GATEWAY_UPGRADE, "UPGRADE");
    }

    @GetMapping("/tasks")
    public ApiResponse<?> tasks(@RequestParam(required = false) String gatewayCode) {
        return ApiResponse.success(taskService.list(gatewayCode));
    }

    @PostMapping("/tasks")
    @RequirePerm({"gateway:task:config", "gateway:task:page"})
    public ApiResponse<?> saveTask(@RequestBody Map<String, Object> body) {
        GatewayTask task = mapper.convertValue(body, GatewayTask.class);
        return ApiResponse.success(taskService.save(task));
    }

    @DeleteMapping("/tasks/{id}")
    @RequirePerm({"gateway:task:config", "gateway:task:page"})
    public ApiResponse<?> deleteTask(@PathVariable String id) {
        taskService.delete(id);
        return ApiResponse.success(true);
    }

    @PostMapping("/tasks/deploy")
    @RequirePerm({"gateway:task:config", "gateway:task:page"})
    public ApiResponse<?> deployTasks(@RequestBody Map<String, Object> body) {
        String gatewayCode = str(body, "gatewayCode");
        List<GatewayTask> tasks = taskService.list(gatewayCode);
        Map<String, Object> payload = taskService.buildTaskListPayload(tasks);
        GatewayCommandLog record = downlinkService.send(gatewayCode, str(body, "deviceId"),
                ServiceType.GATEWAY_CONFIG_TASK_LIST.getCode(), "TASK", payload,
                str(body, "requestId"), str(body, "createdBy"));
        return ApiResponse.success(record);
    }

    private ApiResponse<?> send(Map<String, Object> body, ServiceType serviceType, String commandType) {
        String gatewayCode = str(body, "gatewayCode");
        Object decoded = body.get("serviceDataDecoded");
        Map<String, Object> payload;
        if (decoded == null) {
            if (!serviceType.isEmpty()) {
                return ApiResponse.fail(400, "serviceDataDecoded 必须是 JSON 对象");
            }
            payload = Collections.emptyMap();
        } else if (decoded instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> casted = (Map<String, Object>) decoded;
            payload = casted;
        } else {
            return ApiResponse.fail(400, "serviceDataDecoded 必须是 JSON 对象");
        }

        GatewayCommandLog record = downlinkService.send(gatewayCode, str(body, "deviceId"),
                serviceType.getCode(), commandType, payload,
                str(body, "requestId"), str(body, "createdBy"));
        return ApiResponse.success(record);
    }

    private String str(Map<String, Object> body, String key) {
        Object v = body.get(key);
        return v == null ? null : v.toString();
    }
}
