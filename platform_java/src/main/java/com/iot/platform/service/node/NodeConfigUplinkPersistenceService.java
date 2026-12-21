package com.iot.platform.service.node;

import com.fasterxml.jackson.databind.JsonNode;
import com.iot.platform.model.Node;
import com.iot.platform.repository.node.NodeRepository;
import com.iot.platform.service.converter.JsonNodeUtils;
import com.iot.platform.service.converter.ProcessResult;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.Optional;

/** 0x0C 节点配置上报：把网关当前节点配置落到 iot_node。 */
@Component
public class NodeConfigUplinkPersistenceService {

    private final NodeRepository nodeRepository;

    public NodeConfigUplinkPersistenceService(NodeRepository nodeRepository) {
        this.nodeRepository = nodeRepository;
    }

    public ProcessResult apply(String gatewayCode, JsonNode decoded, Date reportedAt) {
        if (decoded == null || !decoded.isObject()) {
            return ProcessResult.success(0, 1);
        }
        JsonNode nodes = decoded.path("nodes");
        if (!nodes.isArray()) {
            return ProcessResult.success(0, 1);
        }
        Date configTime = JsonNodeUtils.time6Date(decoded.get("configTime"));
        int processed = 0;
        int skipped = 0;
        for (JsonNode item : nodes) {
            String nodeCode = JsonNodeUtils.text(item.get("nodeId"));
            if (nodeCode.isEmpty()) {
                skipped++;
                continue;
            }
            Optional<Node> existing = nodeRepository.findByNodeCode(nodeCode);
            Node node = existing.orElseGet(Node::new);
            boolean isNew = !existing.isPresent();
            if (isNew) {
                node.setNodeCode(nodeCode);
                node.setNodeName(nodeCode);
                node.setGatewayCode(gatewayCode);
                node.setOnline(1);
                node.setIsDeleted(0);
                node.setCreateBy("protocol:0x0C");
                node.setCreateTime(new Date());
            } else if (node.getGatewayCode() == null || node.getGatewayCode().isEmpty()) {
                node.setGatewayCode(gatewayCode);
            }
            Integer nodeType = intOf(item.get("nodeType"));
            if (nodeType != null) {
                node.setNodeType(nodeType);
            }
            Integer reportInterval = intOf(item.get("reportInterval"));
            if (reportInterval != null) {
                node.setReportInterval(reportInterval);
            }
            Integer sensorCount = intOf(item.get("sensorCount"));
            if (sensorCount != null) {
                node.setSensorCount(sensorCount);
            }
            Integer deviceCount = intOf(item.get("deviceCount"));
            if (deviceCount != null) {
                node.setDeviceCount(deviceCount);
            }
            if (configTime != null) {
                node.setConfigTime(configTime);
            }
            node.setUpdateBy("protocol:0x0C");
            node.setUpdateTime(new Date());
            nodeRepository.save(node);
            processed++;
        }
        return ProcessResult.success(processed, skipped);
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
