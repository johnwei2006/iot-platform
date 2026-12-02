package com.iot.platform.service.node;

import com.fasterxml.jackson.databind.JsonNode;
import com.iot.platform.model.Node;
import com.iot.platform.model.Sensor;
import com.iot.platform.repository.node.NodeRepository;
import com.iot.platform.repository.sensor.SensorRepository;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.converter.JsonNodeUtils;
import com.iot.platform.service.converter.SensorMetadataRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.Optional;

/**
 * 传感器配置元数据登记共用逻辑：0x10 上行配置上报与 0x11 下行配置下发都调用。
 *
 * <p>从旧 SensorConfigConverter 迁入，保留 (stationcode, nodecode, channel) 内存缓存、
 * iot_sensor upsert 与节点自动建档行为。
 */
@Component
public class SensorConfigUplinkSupport {

    private static final Logger log = LoggerFactory.getLogger(SensorConfigUplinkSupport.class);

    private final SensorMetadataRegistry registry;
    private final SensorRepository sensorRepository;
    private final NodeRepository nodeRepository;

    public SensorConfigUplinkSupport(SensorMetadataRegistry registry,
                                     SensorRepository sensorRepository,
                                     NodeRepository nodeRepository) {
        this.registry = registry;
        this.sensorRepository = sensorRepository;
        this.nodeRepository = nodeRepository;
    }

    public ProcessResult apply(String stationcode, String fallbackNodecode, JsonNode decoded) {
        if (decoded == null || !decoded.isObject()) {
            return ProcessResult.success(0, 1);
        }
        JsonNode sensors = decoded.get("sensors");
        if (sensors == null || !sensors.isArray()) {
            log.debug("sensor config without sensors array: station={}", stationcode);
            return ProcessResult.success(0, 1);
        }
        String nodecode = JsonNodeUtils.text(decoded.get("nodeId"));
        if (nodecode.isEmpty()) {
            nodecode = JsonNodeUtils.text(fallbackNodecode);
        }
        Node node = sensorRepository == null ? null : ensureNode(stationcode, nodecode);
        int processed = 0;
        int skipped = 0;
        for (JsonNode sensor : sensors) {
            if (sensor == null || !sensor.isObject()) {
                skipped++;
                continue;
            }
            int channel = sensor.path("channel").asInt(-1);
            if (channel < 0) {
                skipped++;
                continue;
            }
            String sensorType = JsonNodeUtils.text(sensor.get("sensorType"));
            String sensorCode = JsonNodeUtils.text(sensor.get("sensorCode"));
            if (sensorCode.isEmpty()) {
                sensorCode = "CH" + channel;
            }
            registry.register(stationcode, nodecode, channel, sensorCode, sensorType);
            if (sensorRepository != null) {
                upsertSensor(sensorCode, sensorType, channel, node);
            }
            processed++;
        }
        log.debug("sensor config applied: station={} nodecode={} registered={} skipped={}",
                stationcode, nodecode, processed, skipped);
        return ProcessResult.success(processed, skipped);
    }

    private Node ensureNode(String gatewayCode, String nodeCode) {
        if (nodeCode == null || nodeCode.isEmpty()) {
            return null;
        }
        Optional<Node> existing = nodeRepository.findByNodeCode(nodeCode);
        if (existing.isPresent()) {
            return existing.get();
        }
        Node node = new Node();
        node.setNodeCode(nodeCode);
        node.setNodeName(nodeCode);
        node.setGatewayCode(gatewayCode);
        node.setCreateTime(new Date());
        node.setUpdateTime(new Date());
        node.setIsDeleted(0);
        node.setOnline(1);
        return nodeRepository.save(node);
    }

    private void upsertSensor(String sensorCode, String sensorType, int channel, Node node) {
        Date now = new Date();
        Sensor s = sensorRepository.findBySensorCode(sensorCode).orElseGet(() -> {
            Sensor created = new Sensor();
            created.setSensorCode(sensorCode);
            created.setSensorName(sensorCode);
            created.setCreateTime(now);
            created.setCreateBy("protocol:0x10");
            created.setIsDeleted(0);
            return created;
        });
        s.setSensorClassType(sensorType);
        s.setChannel(String.valueOf(channel));
        if (node != null) {
            s.setNodeCode(node.getNodeCode());
            s.setOrgCode(node.getOrgCode());
            s.setOwnerUserId(node.getOwnerUserId());
        }
        s.setUpdateTime(now);
        s.setUpdateBy("protocol:0x10");
        sensorRepository.save(s);
    }
}
