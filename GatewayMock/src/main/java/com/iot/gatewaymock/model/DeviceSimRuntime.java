package com.iot.gatewaymock.model;

import java.io.IOException;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 配置化的多节点网关模拟运行时：从 JSON 画像加载节点/传感器/控制设备，
 * 维护控制设备的有状态开关与开度，并按模式实时计算传感器读数。
 *
 * <p>画像结构（--profile=<path>）：
 * <pre>{@code
 * {
 *   "gatewayId": "30261128001",
 *   "nodes": [
 *     { "nodeId": "a0261216001",
 *       "sensors": [
 *         {"channel":1,"code":"a126121600101","type":9002,"mode":"device-state","device":"b226121600104"},
 *         {"channel":2,"code":"a126121600102","type":1401,"mode":"wave","base":1520,"amplitude":150,"period":900}
 *       ] },
 *     { "nodeId": "b0261216001",
 *       "devices": [
 *         {"channel":4,"code":"b226121600104","type":9002,"kind":"level","initial":65}
 *       ] }
 *   ]
 * }
 * }</pre>
 *
 * <p>传感器模式：fixed（固定 base）；wave（base±amplitude 正弦波动，period 秒一周）；
 * device-state（跟随设备：开关设备开→base/关→0，开度设备→当前开度）；
 * device-flow（设备开→base±amplitude 波动，关→0）；accumulate（按 perHour 随时间累积）。
 * 设备类型：switch（开/关）；level（0-100 开度）。
 */
public final class DeviceSimRuntime {

    /** 控制设备运行状态：on 为开关量，level 为开度（0-100，仅 level 设备使用）。 */
    public static final class DeviceState {
        private volatile boolean on;
        private volatile int level;

        DeviceState(boolean on, int level) {
            this.on = on;
            this.level = level;
        }

        public boolean isOn() {
            return on;
        }

        public int getLevel() {
            return level;
        }

        /** 0x1A 的 value 字段：level 设备报当前开度，其余设备报 0。 */
        public int reportValue(DeviceDef def) {
            return def != null && def.isLevel() ? level : 0;
        }
    }

    public static final class SensorDef {
        private final int channel;
        private final String code;
        private final int type;
        private final String mode;
        private final int base;
        private final int amplitude;
        private final int periodSec;
        private final int min;
        private final int max;
        private final String device;
        private final double perHour;
        private double accumulator;
        private long lastAccumulateMs = System.currentTimeMillis();

        SensorDef(JsonNode node) {
            this.channel = node.path("channel").asInt(1);
            this.code = node.path("code").asText("");
            this.type = node.path("type").asInt(0);
            this.mode = node.path("mode").asText("fixed");
            this.base = node.path("base").asInt(0);
            this.amplitude = node.path("amplitude").asInt(0);
            this.periodSec = node.path("period").asInt(600);
            this.min = node.path("min").asInt(0);
            this.max = node.path("max").asInt(Integer.MAX_VALUE);
            this.device = node.path("device").asText(null);
            this.perHour = node.path("perHour").asDouble(0);
            this.accumulator = node.path("start").asDouble(0);
        }

        public int getChannel() {
            return channel;
        }

        public String getCode() {
            return code;
        }

        public int getType() {
            return type;
        }
    }

    public static final class DeviceDef {
        private final int channel;
        private final String code;
        private final int type;
        private final String kind;
        private final int initial;

        DeviceDef(JsonNode node) {
            this.channel = node.path("channel").asInt(1);
            this.code = node.path("code").asText("");
            this.type = node.path("type").asInt(0);
            this.kind = node.path("kind").asText("switch");
            this.initial = node.path("initial").asInt(0);
        }

        public int getChannel() {
            return channel;
        }

        public String getCode() {
            return code;
        }

        public int getType() {
            return type;
        }

        public boolean isLevel() {
            return "level".equals(kind);
        }

        private DeviceState initialState() {
            if (isLevel()) {
                int level = Math.max(0, Math.min(100, initial));
                return new DeviceState(level > 0, level);
            }
            return new DeviceState(initial != 0, 0);
        }
    }

    public static final class NodeDef {
        private final String nodeId;
        private final List<SensorDef> sensors;
        private final List<DeviceDef> devices;

        NodeDef(JsonNode node) {
            this.nodeId = node.path("nodeId").asText("");
            List<SensorDef> sensorList = new ArrayList<>();
            for (JsonNode sensor : node.path("sensors")) {
                sensorList.add(new SensorDef(sensor));
            }
            this.sensors = Collections.unmodifiableList(sensorList);
            List<DeviceDef> deviceList = new ArrayList<>();
            for (JsonNode device : node.path("devices")) {
                deviceList.add(new DeviceDef(device));
            }
            this.devices = Collections.unmodifiableList(deviceList);
        }

        public String getNodeId() {
            return nodeId;
        }

        public List<SensorDef> getSensors() {
            return sensors;
        }

        public List<DeviceDef> getDevices() {
            return devices;
        }
    }

    private final String gatewayId;
    private final List<NodeDef> nodes;
    private final Map<String, NodeDef> nodeIndex;
    private final Map<String, DeviceDef> deviceIndex;
    private final Map<String, DeviceState> deviceStates = new ConcurrentHashMap<>();

    private DeviceSimRuntime(String gatewayId, List<NodeDef> nodes) {
        this.gatewayId = gatewayId;
        this.nodes = Collections.unmodifiableList(nodes);
        Map<String, NodeDef> nodeMap = new LinkedHashMap<>();
        Map<String, DeviceDef> deviceMap = new HashMap<>();
        for (NodeDef node : nodes) {
            nodeMap.put(node.getNodeId(), node);
            for (DeviceDef device : node.getDevices()) {
                deviceMap.put(device.getCode(), device);
                deviceStates.put(device.getCode(), device.initialState());
            }
        }
        this.nodeIndex = Collections.unmodifiableMap(nodeMap);
        this.deviceIndex = Collections.unmodifiableMap(deviceMap);
    }

    /** 从 JSON 文件加载画像；结构非法时抛 IOException/IllegalArgumentException。 */
    public static DeviceSimRuntime load(String path) throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        JsonNode root = mapper.readTree(Paths.get(path).toFile());
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("profile root must be a JSON object: " + path);
        }
        String gatewayId = root.path("gatewayId").asText("");
        if (gatewayId.isEmpty() || gatewayId.length() > 11) {
            throw new IllegalArgumentException("profile gatewayId must be 1..11 chars: " + gatewayId);
        }
        List<NodeDef> nodes = new ArrayList<>();
        for (JsonNode node : root.path("nodes")) {
            NodeDef def = new NodeDef(node);
            if (def.getNodeId().isEmpty() || def.getNodeId().length() > 11) {
                throw new IllegalArgumentException("profile nodeId must be 1..11 chars: " + def.getNodeId());
            }
            nodes.add(def);
        }
        if (nodes.isEmpty()) {
            throw new IllegalArgumentException("profile must define at least one node");
        }
        return new DeviceSimRuntime(gatewayId, nodes);
    }

    public String getGatewayId() {
        return gatewayId;
    }

    public List<NodeDef> getNodes() {
        return nodes;
    }

    public NodeDef node(String nodeId) {
        return nodeIndex.get(nodeId);
    }

    public int sensorCount() {
        int total = 0;
        for (NodeDef node : nodes) {
            total += node.getSensors().size();
        }
        return total;
    }

    public int deviceCount() {
        int total = 0;
        for (NodeDef node : nodes) {
            total += node.getDevices().size();
        }
        return total;
    }

    /** 计算某路传感器当前读数（协议 sensorValue 为 u32，返回非负整数）。 */
    public int sensorValue(SensorDef sensor, long nowMs) {
        switch (sensor.mode) {
            case "device-state": {
                DeviceState state = sensor.device == null ? null : deviceStates.get(sensor.device);
                if (state == null) {
                    return clamp(sensor.base, sensor.min, sensor.max);
                }
                DeviceDef def = sensor.device == null ? null : deviceIndex.get(sensor.device);
                if (def != null && def.isLevel()) {
                    return clamp(state.on ? state.level : 0, sensor.min, sensor.max);
                }
                return clamp(state.on ? sensor.base : 0, sensor.min, sensor.max);
            }
            case "device-flow": {
                DeviceState state = sensor.device == null ? null : deviceStates.get(sensor.device);
                if (state == null || !state.isOn()) {
                    return 0;
                }
                return clamp(sensor.base + waveComponent(nowMs, sensor), sensor.min, sensor.max);
            }
            case "wave":
                return clamp(sensor.base + waveComponent(nowMs, sensor), sensor.min, sensor.max);
            case "accumulate": {
                long now = Math.max(nowMs, sensor.lastAccumulateMs);
                double hours = (now - sensor.lastAccumulateMs) / 3_600_000.0;
                sensor.lastAccumulateMs = now;
                sensor.accumulator += sensor.perHour * hours;
                return clamp((int) Math.floor(sensor.accumulator), sensor.min, sensor.max);
            }
            case "fixed":
            default:
                return clamp(sensor.base, sensor.min, sensor.max);
        }
    }

    private int waveComponent(long nowMs, SensorDef sensor) {
        if (sensor.amplitude <= 0 || sensor.periodSec <= 0) {
            return 0;
        }
        long periodMs = sensor.periodSec * 1000L;
        double phase = (nowMs % periodMs) / (double) periodMs;
        return (int) Math.round(sensor.amplitude * Math.sin(2 * Math.PI * phase));
    }

    private static int clamp(int value, int min, int max) {
        int lower = Math.max(0, min);
        int upper = Math.max(lower, max);
        return Math.max(lower, Math.min(upper, value));
    }

    /**
     * 应用 0x19 控制命令并更新设备状态（action：1-开关 value 1/0；2-停止；3-开度 value 百分比）。
     * 返回更新后的状态；通道不在画像内时返回 null（调用方按 action 推导兜底）。
     */
    public DeviceState applyControl(String nodeId, int channel, int action, int value) {
        NodeDef node = nodeIndex.get(nodeId);
        if (node == null) {
            return null;
        }
        DeviceDef target = null;
        for (DeviceDef device : node.getDevices()) {
            if (device.getChannel() == channel) {
                target = device;
                break;
            }
        }
        if (target == null) {
            return null;
        }
        DeviceState state = deviceStates.get(target.getCode());
        switch (action) {
            case 1: // 开关
                state.on = value > 0;
                if (target.isLevel() && !state.on) {
                    state.level = 0;
                }
                break;
            case 2: // 停止
                state.on = false;
                break;
            case 3: // 开度
                if (target.isLevel()) {
                    state.level = Math.max(0, Math.min(100, value));
                    state.on = state.level > 0;
                } else {
                    state.on = value > 0;
                }
                break;
            default:
                break;
        }
        return state;
    }

    /** 查询某节点某通道的控制设备定义；不存在时返回 null。 */
    public DeviceDef deviceOf(String nodeId, int channel) {
        NodeDef node = nodeIndex.get(nodeId);
        if (node == null) {
            return null;
        }
        for (DeviceDef device : node.getDevices()) {
            if (device.getChannel() == channel) {
                return device;
            }
        }
        return null;
    }

    /** 查询设备当前状态；未登记的设备返回 null。 */
    public DeviceState stateOf(String deviceCode) {
        return deviceCode == null ? null : deviceStates.get(deviceCode);
    }
}
