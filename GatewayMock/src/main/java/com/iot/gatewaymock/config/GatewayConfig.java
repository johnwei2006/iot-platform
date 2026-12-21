package com.iot.gatewaymock.config;

/** 常驻网关模拟器的全部运行参数（CLI 与默认值）。 */
public final class GatewayConfig {

    private String host = "120.26.254.139";
    private int port = 50001;
    private String deviceId = "30261203001";
    private String nodeId = "c0261203001";
    private String authSecret;
    private String masterToken;
    private int heartbeatIntervalMs = 180_000;
    private int sensorIntervalMs = 300_000;
    private int deviceStatusIntervalMs = 300_000;
    private int connectTimeoutMs = 5_000;
    private int authTimeoutMs = 5_000;
    private int resendIntervalMs = 60_000;
    private int maxResendCount = 8;
    private long maxPendingAgeMs = 10 * 60 * 1_000L;
    private int reconnectBaseMs = 1_000;
    private int reconnectMaxMs = 30_000;
    private int receiveQueueCapacity = 256;
    private FaultControlMode faultControl = FaultControlMode.NONE;
    private int faultDropAfterSec = 0;
    private int faultDropDurationSec = 10;
    private int faultDropPeriodSec = 0;
    private String profilePath;
    private boolean deviceIdExplicit;
    private boolean nodeIdExplicit;
    private boolean help;
    private boolean flow;

    public static GatewayConfig parse(String[] args) {
        GatewayConfig config = new GatewayConfig();
        if (args == null) {
            return config;
        }
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if ("--help".equals(arg) || "-h".equals(arg)) {
                config.help = true;
                continue;
            }
            if ("--flow".equals(arg)) {
                config.flow = true;
                continue;
            }
            int eq = arg.indexOf('=');
            String key = eq > 0 ? arg.substring(0, eq) : arg;
            String inline = eq > 0 ? arg.substring(eq + 1) : null;
            switch (key) {
                case "--host": config.host = value(args, i, inline, key); break;
                case "--port": config.port = Integer.parseInt(value(args, i, inline, key)); break;
                case "--device-id":
                    config.deviceId = value(args, i, inline, key);
                    config.deviceIdExplicit = true;
                    break;
                case "--node-id":
                    config.nodeId = value(args, i, inline, key);
                    config.nodeIdExplicit = true;
                    break;
                case "--profile": config.profilePath = value(args, i, inline, key); break;
                case "--auth-secret": config.authSecret = value(args, i, inline, key); break;
                case "--token": config.masterToken = value(args, i, inline, key); break;
                case "--heartbeat-interval": config.heartbeatIntervalMs = Integer.parseInt(value(args, i, inline, key)); break;
                case "--sensor-interval": config.sensorIntervalMs = Integer.parseInt(value(args, i, inline, key)); break;
                case "--device-status-interval": config.deviceStatusIntervalMs = Integer.parseInt(value(args, i, inline, key)); break;
                // 兼容旧参数：同时设置心跳、传感器与设备状态周期，不再表示“全部 37 类协议”。
                case "--interval":
                    int legacyInterval = Integer.parseInt(value(args, i, inline, key));
                    config.heartbeatIntervalMs = legacyInterval;
                    config.sensorIntervalMs = legacyInterval;
                    config.deviceStatusIntervalMs = legacyInterval;
                    break;
                case "--resend-interval": config.resendIntervalMs = Integer.parseInt(value(args, i, inline, key)); break;
                case "--max-resend": config.maxResendCount = Integer.parseInt(value(args, i, inline, key)); break;
                case "--reconnect-base": config.reconnectBaseMs = Integer.parseInt(value(args, i, inline, key)); break;
                case "--reconnect-max": config.reconnectMaxMs = Integer.parseInt(value(args, i, inline, key)); break;
                case "--fault-control": config.faultControl = FaultControlMode.valueOf(
                        value(args, i, inline, key).replace('-', '_').toUpperCase(java.util.Locale.ROOT)); break;
                case "--fault-drop-after": config.faultDropAfterSec = Integer.parseInt(value(args, i, inline, key)); break;
                case "--fault-drop-duration": config.faultDropDurationSec = Integer.parseInt(value(args, i, inline, key)); break;
                case "--fault-drop-period": config.faultDropPeriodSec = Integer.parseInt(value(args, i, inline, key)); break;
                default: throw new IllegalArgumentException("unknown option: " + key);
            }
            if (inline == null) {
                i++;
            }
        }
        return config;
    }

    private static String value(String[] args, int index, String inline, String key) {
        if (inline != null) {
            return inline;
        }
        if (index + 1 >= args.length) {
            throw new IllegalArgumentException("missing value for " + key);
        }
        return args[index + 1];
    }

    public void validate() {
        if (host == null || host.isEmpty()) {
            throw new IllegalArgumentException("host must not be empty");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("port out of range: " + port);
        }
        if (deviceId == null || deviceId.isEmpty() || deviceId.length() > 11) {
            throw new IllegalArgumentException("deviceId must be 1..11 chars: " + deviceId);
        }
        if (authSecret == null && masterToken == null) {
            throw new IllegalArgumentException("either --auth-secret or --token is required");
        }
        if (authSecret != null && authSecret.getBytes(java.nio.charset.StandardCharsets.US_ASCII).length > 32) {
            throw new IllegalArgumentException("auth secret exceeds 32 bytes");
        }
        if (heartbeatIntervalMs < 1_000 || sensorIntervalMs < 1_000
                || deviceStatusIntervalMs < 1_000) {
            throw new IllegalArgumentException("heartbeat/sensor/device-status interval must be >= 1000ms");
        }
        if (resendIntervalMs < 1_000 || maxResendCount < 0) {
            throw new IllegalArgumentException("invalid resend settings");
        }
        if (reconnectBaseMs < 100 || reconnectMaxMs < reconnectBaseMs) {
            throw new IllegalArgumentException("invalid reconnect backoff settings");
        }
        if (faultDropAfterSec < 0 || faultDropDurationSec < 1 || faultDropPeriodSec < 0) {
            throw new IllegalArgumentException("invalid fault drop settings");
        }
    }

    public static String usage() {
        return String.join("\n",
                "Usage: java -jar gateway-mock.jar [options]",
                "  --flow                      run local self-contained uplink/downlink flow demo",
                "  --host=127.0.0.1            ProxyTcp host",
                "  --port=50001                ProxyTcp TCP port",
                "  --device-id=30261203001     gateway id (<=11 chars)",
                "  --node-id=c0261203001       virtual node id (one node, two sensors, one device)",
                "  --profile=PATH              JSON device profile: multi-node runtime simulation;"
                        + " gatewayId/nodeId fall back to profile values when not explicit",
                "  --auth-secret=SECRET        pre-shared key, 0x69/0x6A handshake",
                "  --token=MST1                master token: 4 ASCII chars or 8 hex chars",
                "  --heartbeat-interval=180000 gateway heartbeat (0x01) period in ms",
                "  --sensor-interval=300000    sensor data (0x18) period in ms",
                "  --device-status-interval=300000 device status (0x1A) period in ms",
                "  --interval=MS               deprecated alias setting all three periods",
                "  --resend-interval=60000     resend interval for unacked uplinks",
                "  --max-resend=8              max resend attempts per uplink",
                "  --reconnect-base=1000       reconnect backoff base ms",
                "  --reconnect-max=30000       reconnect backoff cap ms",
                "  --fault-control=none        device control (0x19) fault: none|no-response|fail",
                "  --fault-drop-after=0        simulate LTE drop N seconds after startup (0=off)",
                "  --fault-drop-duration=10    LTE drop window length in seconds",
                "  --fault-drop-period=0       repeat drop every N seconds (0=drop once)");
    }

    public void setMasterToken(String masterToken) { this.masterToken = masterToken; }
    public void setAuthSecret(String authSecret) { this.authSecret = authSecret; }
    public void setAuthTimeoutMs(int authTimeoutMs) { this.authTimeoutMs = authTimeoutMs; }
    public void setDeviceId(String deviceId) { this.deviceId = deviceId; }
    public void setNodeId(String nodeId) { this.nodeId = nodeId; }
    public void setHeartbeatIntervalMs(int heartbeatIntervalMs) { this.heartbeatIntervalMs = heartbeatIntervalMs; }
    public void setSensorIntervalMs(int sensorIntervalMs) { this.sensorIntervalMs = sensorIntervalMs; }
    public void setDeviceStatusIntervalMs(int deviceStatusIntervalMs) { this.deviceStatusIntervalMs = deviceStatusIntervalMs; }
    /** @deprecated 旧参数同时设置三个周期，仅用于兼容调用方。 */
    @Deprecated
    public void setReportIntervalMs(int reportIntervalMs) {
        this.heartbeatIntervalMs = reportIntervalMs;
        this.sensorIntervalMs = reportIntervalMs;
        this.deviceStatusIntervalMs = reportIntervalMs;
    }
    public void setResendIntervalMs(int resendIntervalMs) { this.resendIntervalMs = resendIntervalMs; }
    public void setMaxResendCount(int maxResendCount) { this.maxResendCount = maxResendCount; }
    public void setReconnectBaseMs(int reconnectBaseMs) { this.reconnectBaseMs = reconnectBaseMs; }
    public void setReconnectMaxMs(int reconnectMaxMs) { this.reconnectMaxMs = reconnectMaxMs; }
    public void setFaultControl(FaultControlMode faultControl) { this.faultControl = faultControl; }
    public void setFaultDropAfterSec(int faultDropAfterSec) { this.faultDropAfterSec = faultDropAfterSec; }
    public void setFaultDropDurationSec(int faultDropDurationSec) { this.faultDropDurationSec = faultDropDurationSec; }
    public void setFaultDropPeriodSec(int faultDropPeriodSec) { this.faultDropPeriodSec = faultDropPeriodSec; }
    public void setProfilePath(String profilePath) { this.profilePath = profilePath; }

    public String getHost() { return host; }
    public int getPort() { return port; }
    public String getDeviceId() { return deviceId; }
    public String getNodeId() { return nodeId; }
    public String getAuthSecret() { return authSecret; }
    public String getMasterToken() { return masterToken; }
    public int getHeartbeatIntervalMs() { return heartbeatIntervalMs; }
    public int getSensorIntervalMs() { return sensorIntervalMs; }
    public int getDeviceStatusIntervalMs() { return deviceStatusIntervalMs; }
    /** @deprecated 返回传感器周期以兼容旧调用方。 */
    @Deprecated
    public int getReportIntervalMs() { return sensorIntervalMs; }
    public int getConnectTimeoutMs() { return connectTimeoutMs; }
    public int getAuthTimeoutMs() { return authTimeoutMs; }
    public int getResendIntervalMs() { return resendIntervalMs; }
    public int getMaxResendCount() { return maxResendCount; }
    public long getMaxPendingAgeMs() { return maxPendingAgeMs; }
    public int getReconnectBaseMs() { return reconnectBaseMs; }
    public int getReconnectMaxMs() { return reconnectMaxMs; }
    public int getReceiveQueueCapacity() { return receiveQueueCapacity; }
    public FaultControlMode getFaultControl() { return faultControl; }
    public int getFaultDropAfterSec() { return faultDropAfterSec; }
    public int getFaultDropDurationSec() { return faultDropDurationSec; }
    public int getFaultDropPeriodSec() { return faultDropPeriodSec; }
    public String getProfilePath() { return profilePath; }
    public boolean isDeviceIdExplicit() { return deviceIdExplicit; }
    public boolean isNodeIdExplicit() { return nodeIdExplicit; }
    public boolean isHelp() { return help; }
    public boolean isFlow() { return flow; }
}
