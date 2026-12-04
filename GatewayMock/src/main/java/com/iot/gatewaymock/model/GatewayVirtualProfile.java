package com.iot.gatewaymock.model;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.iot.gatewaymock.codec.ProtocolCodec;

/**
 * GatewayMock 的虚拟节点画像：一个节点、两路传感器、一路控制设备。
 *
 * <p>编码取自本地库 iot_node / iot_sensor / iot_device_ctrl，不采用截图中的示意编码。
 * 周期上报与查询反馈共用这里的字段，避免报文之间出现不一致的设备画像。
 */
public final class GatewayVirtualProfile {

    public static final String NODE_ID = "c0261203001";
    public static final int NODE_TYPE = 3;
    public static final int NODE_REPORT_INTERVAL = 60;

    /** 本地 iot_device_ctrl.status=0，同时与平台 FEEDBACK_OK=0 一致。 */
    public static final int DEVICE_STATUS = 0;

    private static final int GATEWAY_CONFIG_NODE_REPORT = 12;
    private static final int GATEWAY_CONFIG_SENSOR_REPORT = 16;
    private static final int GATEWAY_CONFIG_DEVICE_REPORT = 20;
    private static final int GATEWAY_SENSOR_DATA_REPORT = 24;
    private static final int GATEWAY_DEVICE_CONTROL_RESPONSE = 26;
    private static final int RESULT_OK = 0;
    private static final String SENSOR_READ_HEX = "";
    private static final String DEVICE_COMMAND_HEX = "";

    private static final List<Sensor> SENSORS = Collections.unmodifiableList(Arrays.asList(
            new Sensor(1, "c126120300101", 1001, 235),
            new Sensor(2, "c126120300102", 1101, 680)));

    private static final List<Device> DEVICES = Collections.unmodifiableList(Arrays.asList(
            new Device(1, "c226120300101", 1001, DEVICE_STATUS)));

    private GatewayVirtualProfile() {
    }

    /** 命令行未显式指定节点时使用本地库中的虚拟节点。 */
    public static String nodeId(String configuredNodeId) {
        return configuredNodeId == null || configuredNodeId.isEmpty()
                ? NODE_ID : configuredNodeId;
    }

    public static int sensorCount() {
        return SENSORS.size();
    }

    public static int deviceCount() {
        return DEVICES.size();
    }

    /** 0x0C 节点配置上报：一个虚拟节点，上报周期与传感器/设备数量取自本地画像。 */
    public static JsonNode nodeReport(ProtocolCodec codec, String nodeId) {
        ObjectNode report = sample(codec, GATEWAY_CONFIG_NODE_REPORT);
        report.put("nodeSize", 1);
        ArrayNode nodes = report.putArray("nodes");
        ObjectNode node = nodes.addObject();
        node.put("nodeType", NODE_TYPE);
        node.put("nodeId", nodeId);
        node.put("reportInterval", NODE_REPORT_INTERVAL);
        node.put("sensorCount", SENSORS.size());
        node.put("deviceCount", DEVICES.size());
        report.set("configTime", currentTime6());
        return report;
    }

    /** 0x10 传感器配置上报：两路传感器，编码与 sensor_class_type 取自本地库。 */
    public static JsonNode sensorConfigReport(ProtocolCodec codec, String nodeId) {
        ObjectNode report = sample(codec, GATEWAY_CONFIG_SENSOR_REPORT);
        report.put("result", RESULT_OK);
        report.put("sensorSize", SENSORS.size());
        ArrayNode sensors = report.putArray("sensors");
        for (Sensor sensor : SENSORS) {
            ObjectNode item = sensors.addObject();
            item.put("channel", sensor.channel);
            item.put("sensorType", sensor.type);
            item.put("sensorCode", sensor.code);
            item.put("readHex", SENSOR_READ_HEX);
        }
        report.set("configTime", currentTime6());
        return report;
    }

    /** 0x14 控制设备配置上报：一路外遮阳设备。 */
    public static JsonNode deviceConfigReport(ProtocolCodec codec, String nodeId) {
        ObjectNode report = sample(codec, GATEWAY_CONFIG_DEVICE_REPORT);
        report.put("nodeId", nodeId);
        report.put("result", RESULT_OK);
        report.put("deviceSize", DEVICES.size());
        ArrayNode devices = report.putArray("devices");
        for (Device device : DEVICES) {
            ObjectNode item = devices.addObject();
            item.put("channel", device.channel);
            item.put("switchType", 0);
            item.put("deviceType", device.type);
            item.put("deviceCode", device.code);
            item.put("onHex", DEVICE_COMMAND_HEX);
            item.put("offHex", DEVICE_COMMAND_HEX);
            item.put("setHex", DEVICE_COMMAND_HEX);
        }
        report.set("configTime", currentTime6());
        return report;
    }

    /** 0x18 传感器数据上报：两路通道均为有效读数，采集时间取当前时间。 */
    public static JsonNode sensorDataReport(ProtocolCodec codec, String nodeId) {
        ObjectNode report = sample(codec, GATEWAY_SENSOR_DATA_REPORT);
        report.put("nodeId", nodeId);
        report.set("collectTime", currentTime6());
        report.put("collectResponse", RESULT_OK);
        report.put("sensorSize", SENSORS.size());
        ArrayNode sensors = report.putArray("sensors");
        for (Sensor sensor : SENSORS) {
            ObjectNode item = sensors.addObject();
            item.put("channel", sensor.channel);
            item.put("channelResult", RESULT_OK);
            item.put("sensorValue", sensor.value);
        }
        return report;
    }

    /**
     * 0x1A 复用为设备状态上报：status 表示设备状态（1-开；2-关），channelResult=0 表示上报有效。
     * 本地 iot_device_ctrl.status=0 视为关（2），非 0 视为开（1）。
     */
    public static int protocolDeviceStatus(int dbStatus) {
        return dbStatus == 0 ? 2 : 1;
    }

    public static JsonNode deviceStatusReport(ProtocolCodec codec, String nodeId) {
        ObjectNode report = sample(codec, GATEWAY_DEVICE_CONTROL_RESPONSE);
        report.put("nodeId", nodeId);
        report.put("controlResponse", RESULT_OK);
        report.put("deviceSize", DEVICES.size());
        ArrayNode devices = report.putArray("devices");
        for (Device device : DEVICES) {
            ObjectNode item = devices.addObject();
            item.put("channel", device.channel);
            item.put("channelResult", RESULT_OK);
            item.put("status", protocolDeviceStatus(device.status));
            item.put("value", 0);
        }
        return report;
    }

    private static ObjectNode sample(ProtocolCodec codec, int serviceType) {
        JsonNode sample = codec.sample(serviceType).deepCopy();
        if (!(sample instanceof ObjectNode)) {
            throw new IllegalStateException("unexpected sample shape for serviceType " + serviceType);
        }
        return (ObjectNode) sample;
    }

    /** 协议 time6 字段：YY MM DD HH MM SS，与 GatewayFrameCodec.currentTime6 一致。 */
    private static ObjectNode currentTime6() {
        LocalDateTime now = LocalDateTime.now();
        ObjectNode time = JsonNodeFactory.instance.objectNode();
        time.put("year", now.getYear() % 100);
        time.put("month", now.getMonthValue());
        time.put("date", now.getDayOfMonth());
        time.put("hour", now.getHour());
        time.put("minute", now.getMinute());
        time.put("second", now.getSecond());
        return time;
    }

    private static final class Sensor {
        final int channel;
        final String code;
        final int type;
        final int value;

        Sensor(int channel, String code, int type, int value) {
            this.channel = channel;
            this.code = code;
            this.type = type;
            this.value = value;
        }
    }

    private static final class Device {
        final int channel;
        final String code;
        final int type;
        final int status;

        Device(int channel, String code, int type, int status) {
            this.channel = channel;
            this.code = code;
            this.type = type;
            this.status = status;
        }
    }
}
