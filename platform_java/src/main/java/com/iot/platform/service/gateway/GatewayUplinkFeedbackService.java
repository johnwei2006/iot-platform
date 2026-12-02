package com.iot.platform.service.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.iot.platform.model.GatewayCommandLog;
import com.iot.platform.model.GatewayConfigSnapshot;
import com.iot.platform.model.GatewayInfoHistory;
import com.iot.platform.repository.gateway.GatewayCommandLogRepository;
import com.iot.platform.repository.gateway.GatewayConfigSnapshotRepository;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.List;
import java.util.UUID;

/**
 * 上行协议 service 共用的网关快照与命令反馈辅助。
 *
 * <p>只被协议 service 调用，不作为 UplinkHandler 注册，避免与 BusinessDispatcherHandler 重复执行。
 */
@Component
public class GatewayUplinkFeedbackService {

    private final GatewayConfigSnapshotRepository snapshotRepository;
    private final GatewayCommandLogRepository commandLogRepository;
    private final GatewayConfigService configService;

    public GatewayUplinkFeedbackService(GatewayConfigSnapshotRepository snapshotRepository,
                                        GatewayCommandLogRepository commandLogRepository,
                                        GatewayConfigService configService) {
        this.snapshotRepository = snapshotRepository;
        this.commandLogRepository = commandLogRepository;
        this.configService = configService;
    }

    /** 记录一条网关上报快照；decoded 为空时 payload 使用 "{}"。 */
    public void recordSnapshot(String gatewayCode, int serviceType, String category,
                               JsonNode decoded, Date reportedAt) {
        if (gatewayCode == null || gatewayCode.isEmpty()) {
            return;
        }
        GatewayConfigSnapshot snapshot = new GatewayConfigSnapshot();
        snapshot.setId(UUID.randomUUID().toString());
        snapshot.setGatewayCode(gatewayCode);
        snapshot.setServiceType(serviceType);
        snapshot.setCategory(category);
        snapshot.setPayload(decoded == null ? "{}" : decoded.toString());
        snapshot.setReportedAt(reportedAt);
        snapshot.setCreatedAt(new Date());
        snapshotRepository.save(snapshot);
    }

    /**
     * 按 serviceType - 1 找到最近一条 PENDING 命令并回写结果。
     * 这是原有 GatewayConfigUplinkHandler 的语义，协议 service 保持不变。
     */
    public void markCommandFeedback(String gatewayCode, int serviceType, JsonNode decoded) {
        if (gatewayCode == null || gatewayCode.isEmpty()) {
            return;
        }
        var q = Wrappers.<GatewayCommandLog>lambdaQuery()
                .eq(GatewayCommandLog::getGatewayCode, gatewayCode)
                .eq(GatewayCommandLog::getServiceType, serviceType - 1)
                .eq(GatewayCommandLog::getStatus, GatewayCommandLog.PENDING)
                .orderByDesc(GatewayCommandLog::getCreatedAt)
                .last("LIMIT 1");
        List<GatewayCommandLog> pending = commandLogRepository.findAll(q);
        if (pending.isEmpty()) {
            return;
        }
        GatewayCommandLog record = pending.get(0);
        String result = resultOf(decoded);
        record.setResult(result);
        record.setReason(reasonOf(decoded));
        record.setStatus(result != null && result.contains("FAIL")
                ? GatewayCommandLog.FAILED : GatewayCommandLog.SUCCESS);
        record.setFinishedAt(new Date());
        commandLogRepository.save(record);
        if (GatewayCommandLog.FAILED.equals(record.getStatus())
                && record.getServiceType() == com.iot.platform.constant.GatewayProtocolConstants.GATEWAY_CONFIG) {
            configService.markFailed(gatewayCode);
        }
    }

    /** 0x06 网关信息上报字段映射。 */
    public static void applyInfoFields(JsonNode src, GatewayInfoHistory dst) {
        dst.setConfigVersion(intOf(src, "configVersion"));
        dst.setGatewayId(textOf(src, "gatewayId"));
        dst.setProjectId(textOf(src, "projectId"));
        dst.setHeartbeatInterval(intOf(src, "heartbeatInterval"));
        dst.setReportInterval(intOf(src, "reportInterval"));
        dst.setRtcTime(textOf(src, "rtcTime"));
        dst.setSystemServerUrl(textOf(src, "systemServerUrl"));
        dst.setSystemServerPort(intOf(src, "systemServerPort"));
        dst.setHardwareVersion(textOf(src, "hardwareVersion"));
        dst.setFirmwareVersion(textOf(src, "firmwareVersion"));
        dst.setGatewayMcuid(textOf(src, "gatewayMcuid"));
        dst.setMemoryTotal(intOf(src, "memoryTotal"));
        dst.setMemoryUsed(intOf(src, "memoryUsed"));
        dst.setFlashTotal(intOf(src, "flashTotal"));
        dst.setFlashUsed(intOf(src, "flashUsed"));
        dst.setUplinkMessageSize(intOf(src, "uplinkMessageSize"));
        dst.setDownlinkMessageSize(intOf(src, "downlinkMessageSize"));
        dst.setBattery(textOf(src, "battery"));
        dst.setAdapterExists(intOf(src, "adapterExists"));
        dst.setChargingEnabled(intOf(src, "chargingEnabled"));
        dst.setLatestRebootTime(textOf(src, "latestRebootTime"));
    }

    private static String resultOf(JsonNode decoded) {
        if (decoded == null || !decoded.has("result")) {
            return null;
        }
        return decoded.get("result").asText();
    }

    private static String reasonOf(JsonNode decoded) {
        if (decoded == null) {
            return null;
        }
        String msg = decoded.path("message").asText("");
        return msg.length() > 255 ? msg.substring(0, 255) : msg;
    }

    private static Integer intOf(JsonNode src, String key) {
        JsonNode value = src.get(key);
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isNumber() || value.isBoolean()) {
            return value.asInt();
        }
        String text = value.asText().trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String textOf(JsonNode src, String key) {
        JsonNode value = src.get(key);
        if (value == null || value.isNull()) {
            return null;
        }
        String text = value.isValueNode() ? value.asText() : value.toString();
        return text.isEmpty() ? null : text;
    }
}
