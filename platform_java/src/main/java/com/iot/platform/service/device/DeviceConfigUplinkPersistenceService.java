package com.iot.platform.service.device;

import com.fasterxml.jackson.databind.JsonNode;
import com.iot.platform.model.DeviceConfig;
import com.iot.platform.repository.device.DeviceConfigRepository;
import com.iot.platform.service.converter.JsonNodeUtils;
import com.iot.platform.service.converter.ProcessResult;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.UUID;

/** 0x14 控制设备配置上报：把完整配置落到 iot_device_config。 */
@Component
public class DeviceConfigUplinkPersistenceService {

    private final DeviceConfigRepository repository;

    public DeviceConfigUplinkPersistenceService(DeviceConfigRepository repository) {
        this.repository = repository;
    }

    public ProcessResult apply(String gatewayCode, JsonNode decoded, Date reportedAt) {
        if (decoded == null || !decoded.isObject()) {
            return ProcessResult.success(0, 1);
        }
        String nodeId = JsonNodeUtils.text(decoded.get("nodeId"));
        if (gatewayCode == null || gatewayCode.isEmpty() || nodeId.isEmpty()) {
            return ProcessResult.success(0, 1);
        }
        JsonNode devices = decoded.path("devices");
        if (!devices.isArray()) {
            return ProcessResult.success(0, 1);
        }
        Date configTime = JsonNodeUtils.time6Date(decoded.get("configTime"));
        Integer result = intOf(decoded.get("result"));
        String payload = decoded.toString();
        int processed = 0;
        int skipped = 0;
        for (JsonNode item : devices) {
            Integer channel = intOf(item.get("channel"));
            if (channel == null || channel < 0) {
                skipped++;
                continue;
            }
            DeviceConfig config = repository.findBy(gatewayCode, nodeId, channel);
            if (config == null) {
                config = new DeviceConfig();
                config.setId(UUID.randomUUID().toString());
                config.setGatewayCode(gatewayCode);
                config.setNodeId(nodeId);
                config.setChannel(channel);
                config.setCreatedAt(new Date());
            }
            config.setDeviceCode(nullIfEmpty(JsonNodeUtils.text(item.get("deviceCode"))));
            config.setSwitchType(intOf(item.get("switchType")));
            config.setDeviceType(intOf(item.get("deviceType")));
            config.setOnHex(nullIfEmpty(JsonNodeUtils.text(item.get("onHex"))));
            config.setOffHex(nullIfEmpty(JsonNodeUtils.text(item.get("offHex"))));
            config.setSetHex(nullIfEmpty(JsonNodeUtils.text(item.get("setHex"))));
            config.setResult(result);
            config.setConfigTime(configTime);
            config.setReportedAt(reportedAt);
            config.setPayload(payload);
            repository.save(config);
            processed++;
        }
        return ProcessResult.success(processed, skipped);
    }

    private static String nullIfEmpty(String text) {
        return text == null || text.isEmpty() ? null : text;
    }

    private static Integer intOf(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.asInt();
        }
        String text = JsonNodeUtils.text(node);
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
