package com.iot.platform.service.node;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.config.TdEngineProperties;
import com.iot.platform.model.Node;
import com.iot.platform.model.Sensor;
import com.iot.platform.model.SensorMetadata;
import com.iot.platform.model.SensorReading;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.repository.node.NodeRepository;
import com.iot.platform.repository.sensor.SensorRepository;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.converter.JsonNodeUtils;
import com.iot.platform.service.converter.SensorMetadataRegistry;
import com.iot.platform.service.gateway.GatewayUplinkFeedbackService;
import com.iot.platform.service.protocol.AbstractUplinkProtocolService;
import com.iot.platform.timeseries.SensorReadingWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** 0x18 网关节点传感器数据上报：元数据补全后写入 TDengine。 */
@Component
public class SensorDataReportProtocolService extends AbstractUplinkProtocolService {

    private static final Logger log = LoggerFactory.getLogger(SensorDataReportProtocolService.class);
    private static final long EPOCH_MILLIS_THRESHOLD = 100000000000L;

    private final SensorMetadataRegistry registry;
    private final TdEngineProperties properties;
    private final SensorReadingWriter writer;
    private final SensorRepository sensorRepository;
    private final NodeRepository nodeRepository;
    private final GatewayUplinkFeedbackService feedbackService;

    @Autowired
    public SensorDataReportProtocolService(SensorMetadataRegistry registry,
                                           TdEngineProperties properties,
                                           SensorReadingWriter writer,
                                           @Autowired(required = false) SensorRepository sensorRepository,
                                           @Autowired(required = false) NodeRepository nodeRepository,
                                           GatewayUplinkFeedbackService feedbackService) {
        super(ServiceType.GATEWAY_SENSOR_DATA_REPORT);
        this.registry = registry;
        this.properties = properties;
        this.writer = writer;
        this.sensorRepository = sensorRepository;
        this.nodeRepository = nodeRepository;
        this.feedbackService = feedbackService;
    }

    @Override
    public ProcessResult process(UplinkMessage message) {
        JsonNode decoded = message.getServiceDataDecoded();
        JsonNode sensors = decoded == null || !decoded.isObject() ? null : decoded.get("sensors");
        if (sensors == null || !sensors.isArray()) {
            log.warn("sensor data report without sensors array: deviceId={} serviceType={}",
                    message.getDeviceId(), message.getServiceType());
            markFeedback(message, decoded);
            return ProcessResult.success(0, 1);
        }

        long ts = resolveTimestamp(decoded.get("collectTime"), fallbackMillis(message));
        String stationcode = JsonNodeUtils.text(message.getDeviceId());
        String nodecode = JsonNodeUtils.text(decoded.get("nodeId"));
        if (nodecode.isEmpty()) {
            nodecode = JsonNodeUtils.text(message.getNodeId());
        }

        List<SensorReading> readings = new ArrayList<SensorReading>();
        int skipped = 0;
        int fallbackCount = 0;
        for (JsonNode sensor : sensors) {
            if (!isValidSensor(sensor)) {
                skipped++;
                continue;
            }
            int channel = sensor.path("channel").asInt();
            SensorMetadata meta = resolveMetadata(stationcode, nodecode, channel);
            if (meta.isFallback()) {
                fallbackCount++;
            }
            double sensorValue = sensor.path("sensorValue").asDouble();
            readings.add(new SensorReading(ts, meta.getSensorType(), stationcode, nodecode,
                    meta.getSensorCode(), properties.unitFor(meta.getSensorType()), sensorValue));
        }

        if (!readings.isEmpty() && writer != null) {
            writer.write(readings);
        }
        if (fallbackCount > 0) {
            log.warn("sensor metadata missing, fallback to channel: deviceId={} nodecode={} count={}",
                    stationcode, nodecode, fallbackCount);
        }
        markFeedback(message, decoded);
        log.debug("sensor data converted: deviceId={} nodecode={} readings={} skipped={} ts={}",
                stationcode, nodecode, readings.size(), skipped, ts);
        return ProcessResult.success(readings.size(), skipped);
    }

    /** 0x18 是 0x17 通知的业务反馈：按 eventId 回写命令，并用 collectResponse 表示采集结果。 */
    private void markFeedback(UplinkMessage message, JsonNode decoded) {
        if (feedbackService == null || message == null) {
            return;
        }
        int collectResponse = decoded == null ? 0 : decoded.path("collectResponse").asInt(0);
        ObjectNode feedback = decoded != null && decoded.isObject()
                ? (ObjectNode) decoded.deepCopy()
                : JsonNodeFactory.instance.objectNode();
        feedback.put("result", collectResponse == 0 ? "SUCCESS" : "FAIL");
        feedback.put("message", collectResponse == 0 ? "sensor data report success"
                : "sensor data report failed: " + collectResponse);
        feedbackService.markCommandFeedback(message.getDeviceId(), serviceType().getCode(),
                feedback, message.getEventId());
    }

    private static boolean isValidSensor(JsonNode sensor) {
        if (sensor == null || !sensor.isObject() || sensor.path("channel").asInt(-1) < 0
                || sensor.path("channelResult").asInt(0) != 0) {
            return false;
        }
        double value = sensor.path("sensorValue").asDouble(Double.NaN);
        return !Double.isNaN(value) && !Double.isInfinite(value);
    }

    private long fallbackMillis(UplinkMessage message) {
        long ts = normalizeEpoch(message.getTimestamp());
        return ts > 0 ? ts : System.currentTimeMillis();
    }

    private SensorMetadata resolveMetadata(String stationcode, String nodecode, int channel) {
        SensorMetadata metadata = registry.lookup(stationcode, nodecode, channel);
        if (metadata != null) {
            return metadata;
        }
        SensorMetadata fromDb = lookupDatabase(stationcode, nodecode, channel);
        if (fromDb != null) {
            registry.register(stationcode, nodecode, channel,
                    fromDb.getSensorCode(), fromDb.getSensorType());
            return registry.lookup(stationcode, nodecode, channel);
        }
        return registry.resolve(stationcode, nodecode, channel);
    }

    private SensorMetadata lookupDatabase(String stationcode, String nodecode, int channel) {
        if (sensorRepository == null || nodeRepository == null
                || nodecode == null || nodecode.isEmpty()) {
            return null;
        }
        try {
            Node node = nodeRepository.findByNodeCode(nodecode).orElse(null);
            if (node == null || !stationcode.equals(node.getGatewayCode())) {
                return null;
            }
            for (Sensor sensor : sensorRepository.findByNodeCode(nodecode)) {
                if (String.valueOf(channel).equals(sensor.getChannel())) {
                    return new SensorMetadata(stationcode, nodecode, channel,
                            sensor.getSensorCode(), sensor.getSensorClassType(), false);
                }
            }
        } catch (Exception e) {
            log.warn("sensor metadata db lookup failed: station={} node={} channel={} reason={}",
                    stationcode, nodecode, channel, e.getMessage());
        }
        return null;
    }

    static long resolveTimestamp(JsonNode collectTime, long fallbackMillis) {
        if (collectTime == null || collectTime.isNull()) {
            return fallbackMillis;
        }
        if (collectTime.isNumber()) {
            long value = normalizeEpoch(collectTime.asLong());
            return value > 0 ? value : fallbackMillis;
        }
        if (collectTime.isTextual()) {
            String text = collectTime.asText().trim();
            byte[] timeBytes = parseHex(text);
            if (timeBytes != null && timeBytes.length == 6) {
                return fromSixBytes(timeBytes, fallbackMillis);
            }
            try {
                long value = normalizeEpoch(Long.parseLong(text));
                return value > 0 ? value : fallbackMillis;
            } catch (NumberFormatException e) {
                return fallbackMillis;
            }
        }
        if (collectTime.isObject()) {
            long value = fromTimeObject(collectTime, fallbackMillis);
            if (value != fallbackMillis) {
                return value;
            }
            JsonNode hex = collectTime.get("hex");
            if (hex != null && hex.isTextual()) {
                byte[] timeBytes = parseHex(hex.asText().trim());
                if (timeBytes != null && timeBytes.length == 6) {
                    return fromSixBytes(timeBytes, fallbackMillis);
                }
            }
        }
        return fallbackMillis;
    }

    private static long fromTimeObject(JsonNode node, long fallbackMillis) {
        int year = node.path("year").asInt(-1);
        int month = node.path("month").asInt(-1);
        int date = node.path("date").asInt(-1);
        int hour = node.path("hour").asInt(-1);
        int minute = node.path("minute").asInt(-1);
        int second = node.path("second").asInt(-1);
        if (year < 0 || month < 1 || month > 12 || date < 1 || date > 31
                || hour < 0 || hour > 23 || minute < 0 || minute > 59 || second < 0 || second > 60) {
            return fallbackMillis;
        }
        try {
            LocalDateTime local = LocalDateTime.of(year < 100 ? 2000 + year : year, month, date,
                    hour, minute, Math.min(second, 59));
            return local.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (DateTimeException e) {
            return fallbackMillis;
        }
    }

    private static long fromSixBytes(byte[] b, long fallbackMillis) {
        return fromTimeParts(b[0] & 0xFF, b[1] & 0xFF, b[2] & 0xFF,
                b[3] & 0xFF, b[4] & 0xFF, b[5] & 0xFF, fallbackMillis);
    }

    private static long fromTimeParts(int year, int month, int date, int hour, int minute,
                                      int second, long fallbackMillis) {
        if (month < 1 || month > 12 || date < 1 || date > 31
                || hour > 23 || minute > 59 || second > 60) {
            return fallbackMillis;
        }
        try {
            LocalDateTime local = LocalDateTime.of(year < 100 ? 2000 + year : year, month, date,
                    hour, minute, Math.min(second, 59));
            return local.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (DateTimeException e) {
            return fallbackMillis;
        }
    }

    static long normalizeEpoch(long value) {
        if (value <= 0) {
            return 0;
        }
        return value < EPOCH_MILLIS_THRESHOLD ? value * 1000 : value;
    }

    private static byte[] parseHex(String text) {
        if (text == null || text.isEmpty() || (text.length() % 2) != 0
                || !text.matches("[0-9a-fA-F]+")) {
            return null;
        }
        byte[] out = new byte[text.length() / 2];
        for (int i = 0; i < out.length; i++) {
            int hi = Character.digit(text.charAt(i * 2), 16);
            int lo = Character.digit(text.charAt(i * 2 + 1), 16);
            out[i] = (byte) ((hi << 4) | lo);
        }
        return out;
    }
}
