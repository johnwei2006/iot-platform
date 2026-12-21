package com.iot.platform.service.node;

import com.fasterxml.jackson.databind.JsonNode;
import com.iot.platform.model.SensorConfig;
import com.iot.platform.repository.sensor.SensorConfigRepository;
import com.iot.platform.service.converter.JsonNodeUtils;
import com.iot.platform.service.converter.ProcessResult;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.UUID;

/** 0x10 传感器配置上报：把完整配置落到 iot_sensor_config。 */
@Component
public class SensorConfigUplinkPersistenceService {

    private final SensorConfigRepository repository;

    public SensorConfigUplinkPersistenceService(SensorConfigRepository repository) {
        this.repository = repository;
    }

    public ProcessResult apply(String gatewayCode, String fallbackNodeId, JsonNode decoded, Date reportedAt) {
        if (decoded == null || !decoded.isObject()) {
            return ProcessResult.success(0, 1);
        }
        JsonNode sensors = decoded.path("sensors");
        if (!sensors.isArray()) {
            return ProcessResult.success(0, 1);
        }
        String nodeId = JsonNodeUtils.text(decoded.get("nodeId"));
        if (nodeId.isEmpty()) {
            nodeId = JsonNodeUtils.text(fallbackNodeId);
        }
        if (gatewayCode == null || gatewayCode.isEmpty() || nodeId.isEmpty()) {
            return ProcessResult.success(0, sensors.size());
        }
        Date configTime = JsonNodeUtils.time6Date(decoded.get("configTime"));
        Integer result = intOf(decoded.get("result"));
        String payload = decoded.toString();
        int processed = 0;
        int skipped = 0;
        for (JsonNode item : sensors) {
            Integer channel = intOf(item.get("channel"));
            if (channel == null || channel < 0) {
                skipped++;
                continue;
            }
            SensorConfig config = repository.findBy(gatewayCode, nodeId, channel);
            if (config == null) {
                config = new SensorConfig();
                config.setId(UUID.randomUUID().toString());
                config.setGatewayCode(gatewayCode);
                config.setNodeId(nodeId);
                config.setChannel(channel);
                config.setCreatedAt(new Date());
            }
            String sensorCode = JsonNodeUtils.text(item.get("sensorCode"));
            if (sensorCode.isEmpty()) {
                sensorCode = "CH" + channel;
            }
            config.setSensorCode(sensorCode);
            config.setSensorType(nullIfEmpty(JsonNodeUtils.text(item.get("sensorType"))));
            config.setReadHex(nullIfEmpty(JsonNodeUtils.text(item.get("readHex"))));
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
