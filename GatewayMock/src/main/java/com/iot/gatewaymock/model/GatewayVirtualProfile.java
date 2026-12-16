package com.iot.gatewaymock.model;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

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

    /** 本地 iot_device_ctrl.status=0 表示初始关闭；0x1A 协议层 status 1-开/2-关。 */
    public static final int DEVICE_STATUS = 0;

    private static final int GATEWAY_CONFIG_NODE_REPORT = 12;
    private static final int GATEWAY_CONFIG_SENSOR_REPORT = 16;
    private static final int GATEWAY_CONFIG_DEVICE_REPORT = 20;
    private static final int GATEWAY_SENSOR_DATA_REPORT = 24;
    private static final int GATEWAY_DEVICE_CONTROL_RESPONSE = 26;
    private static final int GATEWAY_INFO_REPORT = 6;
    /** 0x18/0x10/0x14 的 result 与采集结果约定：0=成功。 */
    private static final int RESULT_OK = 0;
    /** 0x1A 控制反馈约定：1=成功（与平台 FEEDBACK_OK、固件 bool 约定一致）。 */
    private static final int CONTROL_RESULT_OK = 1;
    private static final String SENSOR_READ_HEX = "";
    private static final String DEVICE_COMMAND_HEX = "";

    private static final List<Sensor> SENSORS = Collections.unmodifiableList(Arrays.asList(
            new Sensor(1, "c126120300101", 1001, 235),
            new Sensor(2, "c126120300102", 1101, 680)));

    private static final List<Device> DEVICES = Collections.unmodifiableList(Arrays.asList(
            new Device(1, "c226120300101", 1001, DEVICE_STATUS)));

    private GatewayVirtualProfile() {
    }

    private static volatile DeviceSimRuntime runtime;

    /** 绑定 JSON 画像运行时（--profile）；绑定后各上报按画像多节点生成。 */
    public static void bindRuntime(DeviceSimRuntime sim) {
        runtime = sim;
    }

    /** 当前绑定的画像运行时；未启用 --profile 时为 null（保持单节点静态画像行为）。 */
    public static DeviceSimRuntime boundRuntime() {
        return runtime;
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

    /** 0x0C 节点配置上报：画像模式下上报全部节点，否则单虚拟节点。 */
    public static JsonNode nodeReport(ProtocolCodec codec, String nodeId) {
        ObjectNode report = sample(codec, GATEWAY_CONFIG_NODE_REPORT);
        DeviceSimRuntime sim = runtime;
        if (sim != null) {
            ArrayNode nodes = report.putArray("nodes");
            for (DeviceSimRuntime.NodeDef node : sim.getNodes()) {
                ObjectNode item = nodes.addObject();
                item.put("nodeType", NODE_TYPE);
                item.put("nodeId", node.getNodeId());
                item.put("reportInterval", NODE_REPORT_INTERVAL);
                item.put("sensorCount", node.getSensors().size());
                item.put("deviceCount", node.getDevices().size());
            }
            report.put("nodeSize", sim.getNodes().size());
            report.set("configTime", currentTime6());
            return report;
        }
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

    /** 0x10 传感器配置上报：画像模式按节点画像生成，否则两路静态传感器。 */
    public static JsonNode sensorConfigReport(ProtocolCodec codec, String nodeId) {
        ObjectNode report = sample(codec, GATEWAY_CONFIG_SENSOR_REPORT);
        DeviceSimRuntime sim = runtime;
        if (sim != null) {
            DeviceSimRuntime.NodeDef node = sim.node(nodeId);
            List<DeviceSimRuntime.SensorDef> sensors = node == null
                    ? Collections.emptyList() : node.getSensors();
            report.put("result", RESULT_OK);
            report.put("sensorSize", sensors.size());
            ArrayNode items = report.putArray("sensors");
            for (DeviceSimRuntime.SensorDef sensor : sensors) {
                ObjectNode item = items.addObject();
                item.put("channel", sensor.getChannel());
                item.put("sensorType", sensor.getType());
                item.put("sensorCode", sensor.getCode());
                item.put("readHex", SENSOR_READ_HEX);
            }
            report.set("configTime", currentTime6());
            return report;
        }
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

    /** 0x14 控制设备配置上报：画像模式按节点画像生成，否则一路静态设备。 */
    public static JsonNode deviceConfigReport(ProtocolCodec codec, String nodeId) {
        ObjectNode report = sample(codec, GATEWAY_CONFIG_DEVICE_REPORT);
        DeviceSimRuntime sim = runtime;
        if (sim != null) {
            DeviceSimRuntime.NodeDef node = sim.node(nodeId);
            List<DeviceSimRuntime.DeviceDef> devices = node == null
                    ? Collections.emptyList() : node.getDevices();
            report.put("nodeId", nodeId);
            report.put("result", RESULT_OK);
            report.put("deviceSize", devices.size());
            ArrayNode items = report.putArray("devices");
            for (DeviceSimRuntime.DeviceDef device : devices) {
                ObjectNode item = items.addObject();
                item.put("channel", device.getChannel());
                item.put("switchType", 0);
                item.put("deviceType", device.getType());
                item.put("deviceCode", device.getCode());
                item.put("onHex", DEVICE_COMMAND_HEX);
                item.put("offHex", DEVICE_COMMAND_HEX);
                item.put("setHex", DEVICE_COMMAND_HEX);
            }
            report.set("configTime", currentTime6());
            return report;
        }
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

    /** 0x18 传感器数据上报：画像模式按节点画像实时计算读数，否则两路静态读数。 */
    public static JsonNode sensorDataReport(ProtocolCodec codec, String nodeId) {
        ObjectNode report = sample(codec, GATEWAY_SENSOR_DATA_REPORT);
        DeviceSimRuntime sim = runtime;
        if (sim != null) {
            DeviceSimRuntime.NodeDef node = sim.node(nodeId);
            List<DeviceSimRuntime.SensorDef> sensors = node == null
                    ? Collections.emptyList() : node.getSensors();
            long now = System.currentTimeMillis();
            report.put("nodeId", nodeId);
            report.set("collectTime", currentTime6());
            report.put("collectResponse", RESULT_OK);
            report.put("sensorSize", sensors.size());
            ArrayNode items = report.putArray("sensors");
            for (DeviceSimRuntime.SensorDef sensor : sensors) {
                ObjectNode item = items.addObject();
                item.put("channel", sensor.getChannel());
                item.put("channelResult", RESULT_OK);
                item.put("sensorValue", sim.sensorValue(sensor, now));
            }
            return report;
        }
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
     * 0x1A 复用为设备状态上报：status 表示设备状态（1-开；2-关），channelResult=1 表示上报有效。
     * 本地 iot_device_ctrl.status=0 视为关（2），非 0 视为开（1）。
     */
    public static int protocolDeviceStatus(int dbStatus) {
        return dbStatus == 0 ? 2 : 1;
    }

    /** 0x1A 设备状态上报：画像模式回真实运行状态（status/value），否则静态画像。 */
    public static JsonNode deviceStatusReport(ProtocolCodec codec, String nodeId) {
        ObjectNode report = sample(codec, GATEWAY_DEVICE_CONTROL_RESPONSE);
        DeviceSimRuntime sim = runtime;
        if (sim != null) {
            DeviceSimRuntime.NodeDef node = sim.node(nodeId);
            List<DeviceSimRuntime.DeviceDef> devices = node == null
                    ? Collections.emptyList() : node.getDevices();
            report.put("nodeId", nodeId);
            report.put("controlResponse", CONTROL_RESULT_OK);
            report.put("deviceSize", devices.size());
            ArrayNode items = report.putArray("devices");
            for (DeviceSimRuntime.DeviceDef device : devices) {
                DeviceSimRuntime.DeviceState state = sim.stateOf(device.getCode());
                ObjectNode item = items.addObject();
                item.put("channel", device.getChannel());
                item.put("channelResult", CONTROL_RESULT_OK);
                item.put("status", state != null && state.isOn()
                        ? protocolDeviceStatus(1) : protocolDeviceStatus(0));
                item.put("value", state == null ? 0 : state.reportValue(device));
            }
            return report;
        }
        report.put("nodeId", nodeId);
        report.put("controlResponse", CONTROL_RESULT_OK);
        report.put("deviceSize", DEVICES.size());
        ArrayNode devices = report.putArray("devices");
        for (Device device : DEVICES) {
            ObjectNode item = devices.addObject();
            item.put("channel", device.channel);
            item.put("channelResult", CONTROL_RESULT_OK);
            item.put("status", protocolDeviceStatus(device.status));
            item.put("value", 0);
        }
        return report;
    }

    /**
     * 0x06 网关信息上报：模拟固件 0x06 的机况字段。
     * gatewayMcuid 由 deviceId 派生、同一台设备稳定；内存/flash/电池等按设备基准值
     * 加每次波动随机化，体现"每台网关取值不同"。
     */
    public static JsonNode gatewayInfoReport(ProtocolCodec codec, String deviceId) {
        ObjectNode report = sample(codec, GATEWAY_INFO_REPORT);
        String id = deviceId == null || deviceId.isEmpty() ? NODE_ID : deviceId;
        report.put("gatewayId", id);
        long seed = ((long) id.hashCode()) & 0xFFFFFFFFL;
        report.put("gatewayMcuid", mcuid(seed));
        Random random = new Random(seed ^ System.nanoTime());

        int memoryTotal = 8192 + random.nextInt(9) * 1024;               // 8192..16384 KB
        report.put("memoryTotal", memoryTotal);
        report.put("memoryUsed", memoryTotal / 4 + random.nextInt(memoryTotal / 2));
        int flashTotal = 131072 + random.nextInt(9) * 16384;             // 128..256 MB/1024
        report.put("flashTotal", flashTotal);
        report.put("flashUsed", flashTotal / 3 + random.nextInt(flashTotal / 3));

        float voltage = 3.6f + random.nextFloat() * 0.6f;                // 3.6V..4.2V
        report.put("battery", floatToHex(voltage));
        report.put("adapterExists", random.nextInt(2));
        report.put("chargingEnabled", random.nextInt(2));

        ObjectNode current = currentTime6();
        if (report.path("rtcTime").isObject()) {
            report.set("rtcTime", current);
        }
        if (report.path("latestRebootTime").isObject()) {
            report.set("latestRebootTime", current);
        }
        return report;
    }

    /** 模拟固件 "%08X%08X%08X" 截断为 12 位：同一设备稳定、不同设备不同。 */
    private static String mcuid(long seed) {
        Random random = new Random(seed);
        char[] out = new char[12];
        char[] hex = "0123456789ABCDEF".toCharArray();
        for (int i = 0; i < out.length; i++) {
            out[i] = hex[random.nextInt(hex.length)];
        }
        return new String(out);
    }

    /** IEEE-754 float 的 4 字节小端 hex（与固件 memcpy battery_voltage 到 payload 一致）。 */
    private static String floatToHex(float value) {
        int bits = Float.floatToIntBits(value);
        return String.format("%02x%02x%02x%02x",
                bits & 0xFF, (bits >>> 8) & 0xFF, (bits >>> 16) & 0xFF, (bits >>> 24) & 0xFF);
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
