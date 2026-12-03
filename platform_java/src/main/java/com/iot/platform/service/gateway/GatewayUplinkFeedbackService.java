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
import java.util.Locale;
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

    /** 上报链路沿用 serviceType - 1 的最近 PENDING 命令匹配。 */
    public void markCommandFeedback(String gatewayCode, int serviceType, JsonNode decoded) {
        markCommandFeedback(gatewayCode, serviceType, decoded, 0);
    }

    /**
     * 响应类上行优先按 messageId / payload.requestId 关联命令，未命中时回退 serviceType - 1。
     * 这样 GatewayMock 只回链路 ACK 时仍保持原有行为；一旦 0x0A 等响应携带关联 ID 即可精确回写。
     */
    public void markCommandFeedback(String gatewayCode, int serviceType, JsonNode decoded, int messageId) {
        if (gatewayCode == null || gatewayCode.isEmpty()) {
            return;
        }
        GatewayCommandLog record = null;
        if (messageId > 0) {
            record = pendingOf(commandLogRepository.findByMessageId(messageId), gatewayCode);
        }
        if (record == null && decoded != null) {
            String requestId = textOf(decoded, "requestId");
            if (requestId != null && !requestId.isEmpty()) {
                record = pendingOf(commandLogRepository.findByRequestId(requestId), gatewayCode);
            }
        }
        if (record == null) {
            var q = Wrappers.<GatewayCommandLog>lambdaQuery()
                    .eq(GatewayCommandLog::getGatewayCode, gatewayCode)
                    .eq(GatewayCommandLog::getServiceType, serviceType - 1)
                    .eq(GatewayCommandLog::getStatus, GatewayCommandLog.PENDING)
                    .orderByDesc(GatewayCommandLog::getCreatedAt)
                    .last("LIMIT 1");
            List<GatewayCommandLog> pending = commandLogRepository.findAll(q);
            record = pending.isEmpty() ? null : pending.get(0);
        }
        if (record == null) {
            return;
        }
        String result = resultOf(decoded);
        record.setResult(result);
        record.setReason(reasonOf(decoded));
        record.setStatus(result != null && result.contains("FAIL")
                ? GatewayCommandLog.FAILED : GatewayCommandLog.SUCCESS);
        record.setFinishedAt(new Date());
        commandLogRepository.save(record);
        if (GatewayCommandLog.FAILED.equals(record.getStatus())
                && Integer.valueOf(com.iot.platform.constant.GatewayProtocolConstants.GATEWAY_CONFIG)
                        .equals(record.getServiceType())) {
            configService.markFailed(gatewayCode);
        }
    }

    private static GatewayCommandLog pendingOf(GatewayCommandLog record, String gatewayCode) {
        if (record == null || !GatewayCommandLog.PENDING.equals(record.getStatus())) {
            return null;
        }
        return gatewayCode.equals(record.getGatewayCode()) ? record : null;
    }

    /** 0x06 网关信息上报字段映射。 */
    public static void applyInfoFields(JsonNode src, GatewayInfoHistory dst) {
        dst.setConfigVersion(intOf(src, "configVersion"));
        dst.setGatewayId(textOf(src, "gatewayId"));
        dst.setProjectId(textOf(src, "projectId"));
        dst.setHeartbeatInterval(intOf(src, "heartbeatInterval"));
        dst.setReportInterval(intOf(src, "reportInterval"));
        dst.setRtcTime(time6Of(src, "rtcTime"));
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
        dst.setLatestRebootTime(time6Of(src, "latestRebootTime"));
    }

    /** time6 解码为对象，按固件 _config_time_to_str 的 "20YY-MM-DD HH:mm:ss" 格式落库。 */
    private static String time6Of(JsonNode src, String key) {
        JsonNode value = src.get(key);
        if (value == null || value.isNull()) {
            return null;
        }
        JsonNode year = value.get("year");
        JsonNode month = value.get("month");
        JsonNode date = value.get("date");
        JsonNode hour = value.get("hour");
        JsonNode minute = value.get("minute");
        JsonNode second = value.get("second");
        if (year != null && month != null && date != null
                && hour != null && minute != null && second != null) {
            int y = year.asInt();
            String yearText = y >= 100
                    ? String.format(Locale.ROOT, "%04d", y)
                    : String.format(Locale.ROOT, "20%02d", y);
            return yearText + String.format(Locale.ROOT, "-%02d-%02d %02d:%02d:%02d",
                    month.asInt(), date.asInt(), hour.asInt(), minute.asInt(), second.asInt());
        }
        JsonNode hex = value.get("hex");
        if (hex != null && !hex.isNull()) {
            String text = hex.asText();
            return text.isEmpty() ? null : text;
        }
        return textOf(src, key);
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
