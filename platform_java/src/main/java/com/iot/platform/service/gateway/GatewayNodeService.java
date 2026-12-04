package com.iot.platform.service.gateway;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.mapper.GatewayNodeStatsMapper;
import com.iot.platform.model.Node;
import com.iot.platform.repository.node.NodeRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** 网关节点视图：按网关查节点列表，附传感器/设备数量统计。 */
@Service
public class GatewayNodeService {

    private final NodeRepository nodeRepository;
    private final GatewayNodeStatsMapper statsMapper;

    public GatewayNodeService(NodeRepository nodeRepository, GatewayNodeStatsMapper statsMapper) {
        this.nodeRepository = nodeRepository;
        this.statsMapper = statsMapper;
    }

    /** 节点行：编码/名称/类型/入网时间(createTime)/上报频率 + 传感器与设备数量。 */
    public List<Map<String, Object>> listByGateway(String gatewayCode) {
        List<Node> nodes = nodeRepository.findAll(Wrappers.<Node>lambdaQuery()
                .eq(Node::getGatewayCode, gatewayCode)
                .eq(Node::getIsDeleted, 0)
                .orderByAsc(Node::getNodeCode));
        if (nodes.isEmpty()) {
            return new ArrayList<>();
        }
        List<String> codes = nodes.stream().map(Node::getNodeCode).collect(Collectors.toList());
        Map<String, Integer> sensorCounts = counts(statsMapper.countSensorsByNodeCodes(codes));
        Map<String, Integer> deviceCounts = counts(statsMapper.countDevicesByNodeCodes(codes));

        List<Map<String, Object>> result = new ArrayList<>();
        for (Node node : nodes) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", node.getId());
            item.put("nodeCode", node.getNodeCode());
            item.put("nodeName", node.getNodeName());
            item.put("nodeType", node.getNodeType());
            item.put("gatewayCode", node.getGatewayCode());
            item.put("joinTime", node.getCreateTime());
            item.put("reportInterval", node.getReportInterval());
            item.put("sensorCount", sensorCounts.getOrDefault(node.getNodeCode(), 0));
            item.put("deviceCount", deviceCounts.getOrDefault(node.getNodeCode(), 0));
            result.add(item);
        }
        return result;
    }

    private Map<String, Integer> counts(List<Map<String, Object>> rows) {
        Map<String, Integer> result = new LinkedHashMap<>();
        if (rows == null) {
            return result;
        }
        for (Map<String, Object> row : rows) {
            Object code = row.get("nodeCode");
            Object count = row.get("cnt");
            if (code != null && count instanceof Number) {
                result.put(String.valueOf(code), ((Number) count).intValue());
            }
        }
        return result;
    }
}
