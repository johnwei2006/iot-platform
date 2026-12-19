package com.iot.thirdparty.provision;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.thirdparty.mapper.ThirdDeviceMappingMapper;
import com.iot.thirdparty.mapper.ThirdMetricMappingMapper;
import com.iot.thirdparty.mapper.VirtualDeviceCtrlMapper;
import com.iot.thirdparty.mapper.VirtualGatewayMapper;
import com.iot.thirdparty.mapper.VirtualNodeMapper;
import com.iot.thirdparty.mapper.VirtualSensorMapper;
import com.iot.thirdparty.model.ThirdDeviceMapping;
import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.model.ThirdMetricMapping;
import com.iot.thirdparty.model.VirtualDeviceCtrl;
import com.iot.thirdparty.model.VirtualGateway;
import com.iot.thirdparty.model.VirtualNode;
import com.iot.thirdparty.model.VirtualSensor;
import com.iot.thirdparty.spi.DeviceSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 自动发现 + 自动建档：一厂商=一虚拟网关；一厂商设备=采集节点（挂传感器）+控制节点（挂控制设备）。
 *
 * <p>幂等：所有实体按业务唯一键先查后建（网关 gateway_code、节点 node_code、传感器 sensor_code、
 * 控制设备 device_code、设备映射 vendor+external_id、指标映射 vendor+device+metric）。
 * 默认指标集按设备大类预置，人工可在配置页调整 sensor_class_type / scale / offset。</p>
 */
@Component
public class DeviceProvisioner {

    private static final Logger log = LoggerFactory.getLogger(DeviceProvisioner.class);

    /** 设备大类 → 默认指标（字段 → 内置类型码/单位，null 表示按字段名推断）。 */
    private static final Map<String, Map<String, String[]>> DEFAULT_METRICS = new LinkedHashMap<>();
    static {
        DEFAULT_METRICS.put("VALVE", metrics("press1:3:MPa", "press2:3:MPa",
                "valveSwitchState:4:", "workState:4:", "volt:4:", "battery:4:"));
        DEFAULT_METRICS.put("FERTIGATOR", metrics("ph:4:", "ec:4:", "pr:3:MPa", "fs:5:m3/h",
                "rfq:4:Hz", "cf:4:Hz", "acl:4:", "vt:4:s", "fpt:4:", "fll:5:m3/h", "flu:5:m3/h"));
        DEFAULT_METRICS.put("HEAD", metrics("va:4:V", "vb:4:V", "vc:4:V", "ca:4:A", "cb:4:A",
                "cc:4:A", "wip:3:MPa", "wop:3:MPa", "fs:5:m3/h", "wl:4:", "wls:4:", "fl:4:Hz"));
        DEFAULT_METRICS.put("WEATHER", metrics("t:1:°C", "h:2:%RH", "p:3:hPa", "ws:5:m/s",
                "wc:4:", "wd:4:", "rt:5:mm", "ri:5:mm", "r:5:mm"));
        DEFAULT_METRICS.put("INSECT", metrics("it:1:°C", "dt:1:°C", "rs:5:mm", "il:4:lux"));
        DEFAULT_METRICS.put("SPOR", metrics("att:4:m", "pl:4:", "pt:4:"));
        DEFAULT_METRICS.put("HUIER_VALVE", metrics("instantFlow:5:m3/h", "singleFlow:5:m3",
                "singleTime:4:s", "powerVoltage:4:", "signalStrength:4:",
                "leftOpenAngle:4:", "rightOpenAngle:4:", "runStatus:4:"));
        DEFAULT_METRICS.put("HUIER_FERT", metrics("pipePressure:3:MPa", "totalAccumulation:5:m3",
                "singleAccumulation:5:m3", "fertRuntime:4:s", "tankStatus:4:", "pumpStatus:4:",
                "liquidLow:4:", "pressureLow:4:", "flowLow:4:", "pumpBad:4:", "fertWarn:4:", "washWarn:4:"));
    }

    private final ThirdDeviceMappingMapper deviceMappingMapper;
    private final ThirdMetricMappingMapper metricMappingMapper;
    private final VirtualGatewayMapper gatewayMapper;
    private final VirtualNodeMapper nodeMapper;
    private final VirtualSensorMapper sensorMapper;
    private final VirtualDeviceCtrlMapper deviceCtrlMapper;

    public DeviceProvisioner(ThirdDeviceMappingMapper deviceMappingMapper,
                             ThirdMetricMappingMapper metricMappingMapper,
                             VirtualGatewayMapper gatewayMapper,
                             VirtualNodeMapper nodeMapper,
                             VirtualSensorMapper sensorMapper,
                             VirtualDeviceCtrlMapper deviceCtrlMapper) {
        this.deviceMappingMapper = deviceMappingMapper;
        this.metricMappingMapper = metricMappingMapper;
        this.gatewayMapper = gatewayMapper;
        this.nodeMapper = nodeMapper;
        this.sensorMapper = sensorMapper;
        this.deviceCtrlMapper = deviceCtrlMapper;
    }

    /** 确保厂商设备已建档，返回设备映射；已有则直接返回（幂等）。 */
    public ThirdDeviceMapping ensure(ThirdEndpoint endpoint, DeviceSnapshot snapshot) {
        String vendorCode = endpoint.getVendorCode();
        String externalId = snapshot.getExternalDeviceId();
        ThirdDeviceMapping existing = deviceMappingMapper.selectOne(
                Wrappers.<ThirdDeviceMapping>lambdaQuery()
                        .eq(ThirdDeviceMapping::getVendorCode, vendorCode)
                        .eq(ThirdDeviceMapping::getExternalDeviceId, externalId)
                        .eq(ThirdDeviceMapping::getIsDeleted, 0)
                        .last("LIMIT 1"));
        if (existing != null) {
            return existing;
        }
        synchronized (this) {
            existing = deviceMappingMapper.selectOne(Wrappers.<ThirdDeviceMapping>lambdaQuery()
                    .eq(ThirdDeviceMapping::getVendorCode, vendorCode)
                    .eq(ThirdDeviceMapping::getExternalDeviceId, externalId)
                    .eq(ThirdDeviceMapping::getIsDeleted, 0)
                    .last("LIMIT 1"));
            if (existing != null) {
                return existing;
            }
            String gatewayCode = ensureGateway(endpoint, vendorCode);
            Long seq = deviceMappingMapper.selectCount(Wrappers.<ThirdDeviceMapping>lambdaQuery()
                    .eq(ThirdDeviceMapping::getVendorCode, vendorCode)
                    .eq(ThirdDeviceMapping::getIsDeleted, 0));
            String collectNode = gatewayCode + "_C" + (seq + 1);
            String controlNode = gatewayCode + "_K" + (seq + 1);
            ensureNode(collectNode, gatewayCode, "采集-" + externalId);
            ensureNode(controlNode, gatewayCode, "控制-" + externalId);
            ensureControlDevice(controlNode, vendorCode, externalId);
            Map<String, String[]> defaults = DEFAULT_METRICS.getOrDefault(
                    snapshot.getDeviceCategory(), Map.of());
            int channel = 1;
            for (Map.Entry<String, String[]> entry : defaults.entrySet()) {
                String metric = entry.getKey();
                String sensorCode = shortCode("s_" + vendorCode + "_" + externalId + "_" + metric);
                ensureSensor(sensorCode, collectNode, metric, entry.getValue(), channel);
                ensureMetricMapping(vendorCode, externalId, metric, sensorCode, channel, entry.getValue());
                channel++;
            }
            ThirdDeviceMapping mapping = new ThirdDeviceMapping();
            mapping.setId(UUID.randomUUID().toString());
            mapping.setVendorCode(vendorCode);
            mapping.setGatewayCode(gatewayCode);
            mapping.setExternalDeviceId(externalId);
            mapping.setDeviceCategory(snapshot.getDeviceCategory());
            mapping.setCollectNodeCode(collectNode);
            mapping.setControlNodeCode(controlNode);
            mapping.setExtraParams(jsonOf(snapshot.getExtraParams()));
            mapping.setStatus(0);
            mapping.setCreateTime(new Date());
            mapping.setUpdateTime(new Date());
            mapping.setIsDeleted(0);
            deviceMappingMapper.insert(mapping);
            log.info("third vendor device provisioned: vendor={} externalId={} category={} collect={} control={} sensors={}",
                    vendorCode, externalId, snapshot.getDeviceCategory(), collectNode, controlNode, channel - 1);
            return mapping;
        }
    }

    private String ensureGateway(ThirdEndpoint endpoint, String vendorCode) {
        String code = endpoint.getGatewayCode() == null || endpoint.getGatewayCode().isEmpty()
                ? vendorCode + "_GW" : endpoint.getGatewayCode();
        VirtualGateway existing = gatewayMapper.selectOne(Wrappers.<VirtualGateway>lambdaQuery()
                .eq(VirtualGateway::getGatewayCode, code).last("LIMIT 1"));
        if (existing != null) {
            return code;
        }
        VirtualGateway gateway = new VirtualGateway();
        gateway.setId(UUID.randomUUID().toString());
        gateway.setGatewayCode(code);
        gateway.setName(vendorCode + " 第三方虚拟网关");
        gateway.setGatewayKind("THIRD_REST");
        gateway.setVendorCode(vendorCode);
        gateway.setStatus("OFFLINE");
        gateway.setCreatedAt(new Date());
        gateway.setUpdatedAt(new Date());
        gatewayMapper.insert(gateway);
        log.info("third virtual gateway created: {}", code);
        return code;
    }

    private void ensureNode(String nodeCode, String gatewayCode, String name) {
        VirtualNode existing = nodeMapper.selectOne(Wrappers.<VirtualNode>lambdaQuery()
                .eq(VirtualNode::getNodeCode, nodeCode).last("LIMIT 1"));
        if (existing != null) {
            return;
        }
        VirtualNode node = new VirtualNode();
        node.setId(UUID.randomUUID().toString());
        node.setNodeCode(nodeCode);
        node.setNodeName(name);
        node.setGatewayCode(gatewayCode);
        node.setNodeType(4); // 第三方
        node.setOnline(1);
        node.setCreateTime(new Date());
        node.setUpdateTime(new Date());
        node.setIsDeleted(0);
        nodeMapper.insert(node);
    }

    private void ensureControlDevice(String nodeCode, String vendorCode, String externalId) {
        String deviceCode = shortCode("c_" + vendorCode + "_" + externalId);
        VirtualDeviceCtrl existing = deviceCtrlMapper.selectOne(Wrappers.<VirtualDeviceCtrl>lambdaQuery()
                .eq(VirtualDeviceCtrl::getDeviceCode, deviceCode).last("LIMIT 1"));
        if (existing != null) {
            return;
        }
        VirtualDeviceCtrl device = new VirtualDeviceCtrl();
        device.setId(UUID.randomUUID().toString());
        device.setDeviceCode(deviceCode);
        device.setDeviceName(vendorCode + "-" + externalId);
        device.setNodeCode(nodeCode);
        device.setChannel("1");
        device.setOnline(1);
        device.setCreateTime(new Date());
        device.setIsDeleted(0);
        deviceCtrlMapper.insert(device);
    }

    private void ensureSensor(String sensorCode, String nodeCode, String metric,
                              String[] typeAndUnit, int channel) {
        VirtualSensor existing = sensorMapper.selectOne(Wrappers.<VirtualSensor>lambdaQuery()
                .eq(VirtualSensor::getSensorCode, sensorCode).last("LIMIT 1"));
        if (existing != null) {
            return;
        }
        VirtualSensor sensor = new VirtualSensor();
        sensor.setId(UUID.randomUUID().toString());
        sensor.setSensorCode(sensorCode);
        sensor.setSensorName(metric);
        sensor.setNodeCode(nodeCode);
        sensor.setSensorClassType(typeAndUnit[0]);
        sensor.setUnit(typeAndUnit[1]);
        sensor.setChannel(String.valueOf(channel));
        sensor.setCreateTime(new Date());
        sensor.setIsDeleted(0);
        sensorMapper.insert(sensor);
    }

    private void ensureMetricMapping(String vendorCode, String externalId, String metric,
                                     String sensorCode, int channel, String[] typeAndUnit) {
        ThirdMetricMapping existing = metricMappingMapper.selectOne(
                Wrappers.<ThirdMetricMapping>lambdaQuery()
                        .eq(ThirdMetricMapping::getVendorCode, vendorCode)
                        .eq(ThirdMetricMapping::getExternalDeviceId, externalId)
                        .eq(ThirdMetricMapping::getExternalMetric, metric)
                        .last("LIMIT 1"));
        if (existing != null) {
            return;
        }
        ThirdMetricMapping mapping = new ThirdMetricMapping();
        mapping.setId(UUID.randomUUID().toString());
        mapping.setVendorCode(vendorCode);
        mapping.setExternalDeviceId(externalId);
        mapping.setExternalMetric(metric);
        mapping.setDataKind(ThirdMetricMapping.KIND_SENSOR);
        mapping.setSensorCode(sensorCode);
        mapping.setChannel(channel);
        mapping.setSensorClassType(typeAndUnit[0]);
        mapping.setUnit(typeAndUnit[1]);
        mapping.setScale(BigDecimal.ONE);
        mapping.setOffsetValue(BigDecimal.ZERO);
        mapping.setStatus(0);
        mapping.setIsDeleted(0);
        metricMappingMapper.insert(mapping);
    }

    /** 平台编码列 varchar(50)：超长时截断并保留后缀哈希尾。 */
    static String shortCode(String raw) {
        if (raw.length() <= 50) {
            return raw;
        }
        String suffix = Integer.toHexString(raw.hashCode());
        return raw.substring(0, 50 - suffix.length() - 1) + "_" + suffix;
    }

    private static Map<String, String[]> metrics(String... specs) {
        Map<String, String[]> map = new LinkedHashMap<>();
        for (String spec : specs) {
            String[] parts = spec.split(":");
            map.put(parts[0], new String[]{parts[1], parts.length > 2 ? parts[2] : ""});
        }
        return map;
    }

    private static String jsonOf(Map<String, Object> map) {
        if (map == null || map.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder("{");
        for (Map.Entry<String, Object> e : map.entrySet()) {
            if (sb.length() > 1) {
                sb.append(',');
            }
            sb.append('"').append(e.getKey()).append("\":\"").append(e.getValue()).append('"');
        }
        return sb.append('}').toString();
    }
}
