package com.iot.platform.realtime;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.config.RealtimeProperties;
import com.iot.platform.config.TdEngineProperties;
import com.iot.platform.model.GatewayRealtimeStatus;
import com.iot.platform.model.Node;
import com.iot.platform.model.Sensor;
import com.iot.platform.model.SensorMetadata;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.repository.node.NodeRepository;
import com.iot.platform.repository.sensor.SensorRepository;
import com.iot.platform.service.converter.JsonNodeUtils;
import com.iot.platform.service.converter.SensorMetadataRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 上行链路上的实时状态旁路：每收到一条上行就刷新一次在线快照与最新业务数据。
 *
 * <p>与 MongoDB 持久化、设备在线刷新、告警、业务转换相互独立；本服务吞掉所有异常，
 * 缓存不可用时只限频告警，绝不触发 RabbitMQ 重试或死信。
 */
@Service
public class GatewayRealtimeStatusService {

    private static final Logger log = LoggerFactory.getLogger(GatewayRealtimeStatusService.class);
    private static final long WARN_INTERVAL_MS = 60000L;
    private static final String ONLINE = "ONLINE";

    private final RedisGatewayStatusStore store;
    private final RealtimeProperties properties;
    private final ObjectMapper objectMapper;
    private final SensorMetadataRegistry metadataRegistry;
    private final SensorRepository sensorRepository;
    private final NodeRepository nodeRepository;
    private final TdEngineProperties tdEngineProperties;
    private final AtomicLong lastWarnAt = new AtomicLong(0L);

    /** 保留给单测：无元数据来源时仍使用报文中自带的 sensorCode。 */
    public GatewayRealtimeStatusService(RedisGatewayStatusStore store,
                                       RealtimeProperties properties,
                                       ObjectMapper objectMapper) {
        this(store, properties, objectMapper, null, null, null, null);
    }

    @Autowired
    public GatewayRealtimeStatusService(RedisGatewayStatusStore store,
                                       RealtimeProperties properties,
                                       ObjectMapper objectMapper,
                                       SensorMetadataRegistry metadataRegistry,
                                       SensorRepository sensorRepository,
                                       NodeRepository nodeRepository,
                                       TdEngineProperties tdEngineProperties) {
        this.store = store;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.metadataRegistry = metadataRegistry;
        this.sensorRepository = sensorRepository;
        this.nodeRepository = nodeRepository;
        this.tdEngineProperties = tdEngineProperties;
    }

    public void refresh(UplinkMessage message) {
        if (!properties.isEnabled() || message == null) {
            return;
        }
        String deviceId = JsonNodeUtils.text(message.getGatewayId());
        if (deviceId.isEmpty()) {
            return;
        }
        try {
            store.write(build(message, deviceId));
        } catch (Exception e) {
            long now = System.currentTimeMillis();
            long last = lastWarnAt.get();
            if (now - last >= WARN_INTERVAL_MS && lastWarnAt.compareAndSet(last, now)) {
                log.warn("realtime status refresh failed (degraded, uplink unaffected): deviceId={} reason={}",
                        deviceId, e.getMessage());
            }
        }
    }

    /** 从上行信封构造缓存快照；包级可见以便单测直接断言字段映射。 */
    @SuppressWarnings("unchecked")
    GatewayRealtimeStatus build(UplinkMessage message, String deviceId) {
        GatewayRealtimeStatus status = new GatewayRealtimeStatus();
        long now = System.currentTimeMillis();
        status.setDeviceId(deviceId);
        status.setStatus(ONLINE);
        status.setLastSeen(now);
        status.setUpdatedAt(now);
        status.setTtlSeconds((int) Math.min(
                properties.getTtlSeconds() > 0 ? properties.getTtlSeconds() : 1L,
                Integer.MAX_VALUE));
        status.setServiceType(message.getServiceType());
        status.setProtocolName(message.getProtocolName());
        status.setTransactionType(message.getTransactionType());
        status.setDecodeStatus(message.getDecodeStatus());
        status.setEventId(message.getEventId());
        status.setDeviceTimestamp(message.getTimestamp());
        status.setNodeId(JsonNodeUtils.text(message.getNodeId()));

        JsonNode decoded = message.getServiceDataDecoded();
        if (decoded == null || !decoded.isObject()) {
            return status;
        }
        status.setLatestBusinessData(objectMapper.convertValue(decoded, Map.class));
        String decodedNodeId = JsonNodeUtils.text(decoded.get("nodeId"));
        if (!decodedNodeId.isEmpty()) {
            status.setNodeId(decodedNodeId);
        }
        List<GatewayRealtimeStatus.SensorSnapshot> sensors = extractSensors(
                decoded.get("sensors"), deviceId, JsonNodeUtils.text(status.getNodeId()));
        if (!sensors.isEmpty()) {
            status.setSensors(sensors);
        } else {
            Optional<GatewayRealtimeStatus> previous = store.find(deviceId);
            if (previous.isPresent() && previous.get().getSensors() != null
                    && !previous.get().getSensors().isEmpty()) {
                status.setSensors(previous.get().getSensors());
            }
        }
        return status;
    }

    /** 只保留有效通道读数，规则与时序归档一致：channel 有效、channelResult==0、数值有限。 */
    private List<GatewayRealtimeStatus.SensorSnapshot> extractSensors(
            JsonNode array, String stationcode, String nodecode) {
        List<GatewayRealtimeStatus.SensorSnapshot> result =
                new ArrayList<GatewayRealtimeStatus.SensorSnapshot>();
        if (array == null || !array.isArray()) {
            return result;
        }
        for (JsonNode sensor : array) {
            if (sensor == null || !sensor.isObject()) {
                continue;
            }
            int channel = sensor.path("channel").asInt(-1);
            if (channel < 0 || sensor.path("channelResult").asInt(0) != 0) {
                continue;
            }
            double value = sensor.path("sensorValue").asDouble(Double.NaN);
            if (Double.isNaN(value) || Double.isInfinite(value)) {
                continue;
            }
            String code = JsonNodeUtils.text(sensor.get("sensorCode"));
            String type = JsonNodeUtils.text(sensor.get("sensorType"));
            String unit = JsonNodeUtils.text(sensor.get("unit"));
            if (code.isEmpty()) {
                SensorMetadata meta = resolveMetadata(stationcode, nodecode, channel);
                code = meta.getSensorCode();
                type = meta.getSensorType();
                unit = tdEngineProperties == null ? "" : tdEngineProperties.unitFor(type);
            }
            GatewayRealtimeStatus.SensorSnapshot snapshot =
                    new GatewayRealtimeStatus.SensorSnapshot();
            snapshot.setChannel(channel);
            snapshot.setSensorValue(value);
            snapshot.setSensorCode(code);
            snapshot.setSensorType(type);
            snapshot.setUnit(unit);
            result.add(snapshot);
        }
        return result;
    }

    /** 按通道补真实传感器编码；兼容 iot_sensor.channel 的补零格式（如 01）。 */
    private SensorMetadata resolveMetadata(String stationcode, String nodecode, int channel) {
        if (metadataRegistry == null) {
            return new SensorMetadata(stationcode, nodecode, channel, "CH" + channel, "", true);
        }
        SensorMetadata found = metadataRegistry.lookup(stationcode, nodecode, channel);
        if (found != null) {
            return found;
        }
        if (sensorRepository != null && nodeRepository != null
                && nodecode != null && !nodecode.isEmpty()) {
            try {
                Node node = nodeRepository.findByNodeCode(nodecode).orElse(null);
                if (node != null && stationcode.equals(node.getGatewayCode())) {
                    for (Sensor sensor : sensorRepository.findByNodeCode(nodecode)) {
                        if (channelOf(sensor.getChannel()) == channel) {
                            metadataRegistry.register(stationcode, nodecode, channel,
                                    sensor.getSensorCode(), sensor.getSensorClassType());
                            SensorMetadata fromRegistry =
                                    metadataRegistry.lookup(stationcode, nodecode, channel);
                            if (fromRegistry != null) {
                                return fromRegistry;
                            }
                        }
                    }
                }
            } catch (Exception e) {
                log.debug("realtime sensor metadata lookup failed: station={} node={} channel={} reason={}",
                        stationcode, nodecode, channel, e.getMessage());
            }
        }
        return metadataRegistry.resolve(stationcode, nodecode, channel);
    }

    private static int channelOf(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return -1;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}
