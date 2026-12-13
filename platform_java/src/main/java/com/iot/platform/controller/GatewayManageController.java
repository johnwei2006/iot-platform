package com.iot.platform.controller;

import com.iot.platform.common.ApiResponse;
import com.iot.platform.model.GatewayCommandLog;
import com.iot.platform.model.GatewayConfigSnapshot;
import com.iot.platform.model.GatewayInfoHistory;
import com.iot.platform.security.RequirePerm;
import com.iot.platform.service.gateway.GatewayConfigDownlinkService;
import com.iot.platform.service.gateway.GatewayConfigService;
import com.iot.platform.service.gateway.GatewayInfoHistoryService;
import com.iot.platform.service.gateway.GatewayNodeService;
import com.iot.platform.service.gateway.GatewayOnlineLogService;
import com.iot.platform.service.gateway.GatewayReportService;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 网关管理业务接口：上报查询、信息查询、命令日志、上下线历史与远程重启。
 *
 * <p>鉴权口径：类级 {@link RequirePerm} 作为「进入网关控制台」的门槛 ——
 * 拥有网关信息/配置/节点/任务任一页面（或查看动作）权限点即可读取网关数据；
 * 远程重启为写操作，方法级注解收窄到各页面的「远程重启」动作权限点。</p>
 *
 * <p>这些接口原先完全无鉴权，任何登录用户都能读取任意网关的上报与命令日志，
 * 本次一并补上权限点校验。</p>
 */
@RestController
@RequestMapping("/api/gateway-manage")
@RequirePerm({
        "gateway:info:page", "gateway:info:view",
        "gateway:config:page", "gateway:config:view",
        "gateway:node:page", "gateway:node:view",
        "gateway:task:page", "gateway:task:view",
        "production:gateway:page", "production:gateway:view",
        "production:node:page",
        "production:device_control:page",
        "iot:control:page"})
public class GatewayManageController {

    private final GatewayReportService reportService;
    private final GatewayConfigDownlinkService downlinkService;
    private final GatewayInfoHistoryService infoHistoryService;
    private final GatewayConfigService configService;
    private final GatewayNodeService nodeService;
    private final GatewayOnlineLogService onlineLogService;

    public GatewayManageController(GatewayReportService reportService,
                                   GatewayConfigDownlinkService downlinkService,
                                   GatewayInfoHistoryService infoHistoryService,
                                   GatewayConfigService configService,
                                   GatewayNodeService nodeService,
                                   GatewayOnlineLogService onlineLogService) {
        this.reportService = reportService;
        this.downlinkService = downlinkService;
        this.infoHistoryService = infoHistoryService;
        this.configService = configService;
        this.nodeService = nodeService;
        this.onlineLogService = onlineLogService;
    }

    /** 网关下节点列表：编码/名称/类型/入网时间/上报频率 + 传感器与设备数量统计。 */
    @GetMapping("/nodes")
    public ApiResponse<?> nodes(@RequestParam String gatewayCode) {
        return ApiResponse.success(nodeService.listByGateway(gatewayCode));
    }

    @GetMapping("/reports")
    public ApiResponse<?> reports(@RequestParam(required = false) String gatewayCode,
                                  @RequestParam(required = false) Integer serviceType,
                                  @RequestParam(defaultValue = "100") int limit) {
        return ApiResponse.success(reportService.list(gatewayCode, serviceType, limit));
    }

    @GetMapping("/info-history")
    public ApiResponse<?> infoHistory(@RequestParam(required = false) String gatewayCode,
                                      @RequestParam(defaultValue = "1") int page,
                                      @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.success(infoHistoryService.page(gatewayCode, page, size));
    }

    /** 网关最新上报信息：配置字段来自 iot_gateway_config，0x06 字段来自 iot_gateway_info 最新记录。 */
    @GetMapping("/info")
    public ApiResponse<?> info(@RequestParam String gatewayCode) {
        Map<String, Object> result = new LinkedHashMap<>();
        GatewayConfigSnapshot config = configService.latestSuccess(gatewayCode);
        result.put("configVersion", config == null ? null : config.getConfigVersion());
        result.put("gatewayId", config == null ? null : config.getGatewayId());
        result.put("projectId", config == null ? null : config.getProjectId());
        result.put("heartbeatInterval", config == null ? null : config.getHeartbeatInterval());
        result.put("reportInterval", config == null ? null : config.getReportInterval());
        result.put("systemServerUrl", config == null ? null : config.getSystemServerUrl());
        result.put("systemServerPort", config == null ? null : config.getSystemServerPort());
        GatewayInfoHistory info = infoHistoryService.latest(gatewayCode);
        if (info != null) {
            result.put("rtcTime", info.getRtcTime());
            result.put("hardwareVersion", info.getHardwareVersion());
            result.put("firmwareVersion", info.getFirmwareVersion());
            result.put("gatewayMcuid", info.getGatewayMcuid());
            result.put("memoryTotal", info.getMemoryTotal());
            result.put("memoryUsed", info.getMemoryUsed());
            result.put("flashTotal", info.getFlashTotal());
            result.put("flashUsed", info.getFlashUsed());
            result.put("uplinkMessageSize", info.getUplinkMessageSize());
            result.put("downlinkMessageSize", info.getDownlinkMessageSize());
            result.put("battery", info.getBattery());
            result.put("adapterExists", info.getAdapterExists());
            result.put("chargingEnabled", info.getChargingEnabled());
            result.put("latestRebootTime", info.getLatestRebootTime());
            result.put("reportedAt", info.getReportedAt());
        }
        return ApiResponse.success(result);
    }

    @GetMapping("/commands")
    public ApiResponse<?> commands(@RequestParam(required = false) String gatewayCode,
                                   @RequestParam(required = false) Integer serviceType,
                                   @RequestParam(defaultValue = "100") int limit) {
        return ApiResponse.success(downlinkService.logs(gatewayCode, serviceType, limit));
    }

    /** 网关 TCP 上下线历史：时间倒序分页（ProxyTcp 连接事件经 MQ 落库）。 */
    @GetMapping("/online-log")
    public ApiResponse<?> onlineLog(@RequestParam(required = false) String gatewayCode,
                                    @RequestParam(defaultValue = "1") int page,
                                    @RequestParam(defaultValue = "10") int size) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", onlineLogService.count(gatewayCode));
        result.put("records", onlineLogService.list(gatewayCode, page, size));
        return ApiResponse.success(result);
    }

    @PostMapping("/reboot")
    @RequirePerm({"gateway:info:reboot", "gateway:config:reboot",
            "gateway:node:reboot", "gateway:task:reboot", "production:gateway:reboot"})
    public ApiResponse<?> reboot(@RequestBody Map<String, Object> body) {
        String gatewayCode = str(body, "gatewayCode");
        int appType = body.containsKey("appType") ? ((Number) body.get("appType")).intValue() : 1;
        GatewayCommandLog record = downlinkService.reboot(gatewayCode, str(body, "deviceId"), appType,
                str(body, "requestId"), str(body, "createdBy"));
        return ApiResponse.success(record);
    }

    private String str(Map<String, Object> body, String key) {
        Object v = body.get(key);
        return v == null ? null : v.toString();
    }
}
