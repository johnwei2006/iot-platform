package com.iot.gatewaymock.uplink;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.fasterxml.jackson.databind.JsonNode;
import com.iot.gatewaymock.codec.GatewayFrameCodec;
import com.iot.gatewaymock.codec.ProtocolCodec;
import com.iot.gatewaymock.config.GatewayConfig;
import com.iot.gatewaymock.model.DeviceSimRuntime;
import com.iot.gatewaymock.model.GatewayVirtualProfile;
import com.iot.gatewaymock.net.GatewayConnection;
import com.iot.gatewaymock.uplink.UplinkResendQueue.PendingUplink;

/** 常驻周期上报：心跳、传感器数据与设备状态各自计时，其它业务报文不再周期发送。 */
public final class PeriodicUplinkReporter {

    private static final Logger log = LoggerFactory.getLogger(PeriodicUplinkReporter.class);

    public static final int HEARTBEAT_SERVICE_TYPE = 0x01;
    public static final int SENSOR_DATA_SERVICE_TYPE = 0x18;
    /** 复用 0x1A 控制反馈承载设备状态：status 表示设备状态（1-开；2-关），channelResult=0 表示上报有效。 */
    public static final int DEVICE_STATUS_SERVICE_TYPE = 0x1A;
    /** 0x04 时间同步申请：网关发起的空报文，认证成功后发送一次。 */
    public static final int TIME_SYNC_REQUEST_SERVICE_TYPE = 0x04;

    private static final List<Integer> SCHEDULED_SERVICE_TYPES = Collections.unmodifiableList(
            Arrays.asList(HEARTBEAT_SERVICE_TYPE, SENSOR_DATA_SERVICE_TYPE,
                    DEVICE_STATUS_SERVICE_TYPE));
    private static final long TICK_MS = 1_000L;
    private static final int ID_MIN = 1;
    private static final int ID_STEP_MAX = 4_096;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final GatewayConfig config;
    private final ProtocolCodec codec;
    private final GatewayConnection connection;
    private final Supplier<byte[]> tokenSupplier;
    private final UplinkResendQueue resendQueue;
    private final BooleanSupplier canSend;

    private final AtomicInteger messageSequence = new AtomicInteger(randomId());
    private final AtomicInteger eventSequence = new AtomicInteger(randomId());
    private final AtomicInteger cycle = new AtomicInteger();
    private final AtomicInteger heartbeatCount = new AtomicInteger();
    private final AtomicInteger sensorCount = new AtomicInteger();
    private final AtomicInteger deviceStatusCount = new AtomicInteger();

    private volatile boolean running;
    private volatile long lastHeartbeatMs;
    private volatile long lastSensorMs;
    private volatile long lastDeviceStatusMs;
    private Thread thread;

    public PeriodicUplinkReporter(GatewayConfig config, ProtocolCodec codec,
                                  GatewayConnection connection, Supplier<byte[]> tokenSupplier,
                                  UplinkResendQueue resendQueue, BooleanSupplier canSend) {
        this.config = config;
        this.codec = codec;
        this.connection = connection;
        this.tokenSupplier = tokenSupplier;
        this.resendQueue = resendQueue;
        this.canSend = canSend;
    }

    /** 周期上报只允许心跳(0x01)、传感器数据(0x18)与设备状态(0x1A)。 */
    public static List<Integer> scheduledServiceTypes() {
        return SCHEDULED_SERVICE_TYPES;
    }

    public void start() {
        if (running) {
            return;
        }
        running = true;
        long now = System.currentTimeMillis();
        lastHeartbeatMs = now;
        lastSensorMs = now;
        lastDeviceStatusMs = now;
        thread = new Thread(this::loop, "gateway-mock-report");
        thread.setDaemon(true);
        thread.start();
    }

    public void stop() {
        running = false;
        if (thread != null) {
            thread.interrupt();
        }
    }

    private void loop() {
        while (running) {
            try {
                Thread.sleep(TICK_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            if (!running) {
                break;
            }
            long now = System.currentTimeMillis();
            int expired = resendQueue.expire(now);
            if (expired > 0) {
                log.warn("discarded {} stale pending uplinks (max resend/age reached)", expired);
            }
            if (!canSend.getAsBoolean()) {
                continue;
            }
            resendDue(now);
            if (now - lastHeartbeatMs >= config.getHeartbeatIntervalMs()) {
                sendScheduled(HEARTBEAT_SERVICE_TYPE, "heartbeat", now, false);
                lastHeartbeatMs = now;
            }
            if (now - lastSensorMs >= config.getSensorIntervalMs()) {
                sendPerNode(SENSOR_DATA_SERVICE_TYPE, "sensor data", now, true);
                lastSensorMs = now;
            }
            if (now - lastDeviceStatusMs >= config.getDeviceStatusIntervalMs()) {
                sendPerNode(DEVICE_STATUS_SERVICE_TYPE, "device status", now, true);
                lastDeviceStatusMs = now;
            }
        }
    }

    /** 重发同一业务：eventId 不变，messageId 每轮刷新并按新 ID 等待 ACK。 */
    void resendDue(long now) {
        List<PendingUplink> due = resendQueue.due(now, this::nextMessageId);
        for (PendingUplink entry : due) {
            try {
                connection.send(entry.getPayload());
                log.info("resend uplink eventId={} messageId={} type={} (0x{}) attempt={}",
                        entry.getEventId(), entry.getMessageId(), entry.getServiceType(),
                        String.format("%02X", entry.getServiceType()), entry.getResendCount());
            } catch (IOException e) {
                log.warn("resend failed eventId={} messageId={}: {}",
                        entry.getEventId(), entry.getMessageId(), e.getMessage());
            }
        }
    }

    /**
     * 时间同步申请（0x04 空报文）：认证成功后调用，模拟真实网关开机校时。
     * 与心跳同为无重发队列的一次性上行；丢失时依赖重连后再次触发。
     */
    public void sendTimeSyncRequest() {
        int sequence = cycle.incrementAndGet();
        try {
            int messageId = nextMessageId();
            int eventId = nextEventId();
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(),
                    transportNodeId(), TIME_SYNC_REQUEST_SERVICE_TYPE, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, messageId,
                    tokenSupplier.get(), new byte[0]);
            connection.send(payload);
            log.info("time sync request sent (0x04): sequence={} messageId={} eventId={}",
                    sequence, messageId, eventId);
        } catch (RuntimeException | IOException e) {
            log.warn("time sync request (0x04) failed: {}", e.getMessage());
        }
    }

    void sendScheduled(int serviceType, String label, long now, boolean trackResend) {
        sendNodeScheduled(serviceType, label, transportNodeId(), now, trackResend);
    }

    /** 画像模式按节点逐帧发送：每个业务节点一帧，transport nodeId 即业务节点。 */
    private void sendPerNode(int serviceType, String label, long now, boolean trackResend) {
        DeviceSimRuntime sim = GatewayVirtualProfile.boundRuntime();
        if (sim == null) {
            sendNodeScheduled(serviceType, label, transportNodeId(), now, trackResend);
            return;
        }
        for (DeviceSimRuntime.NodeDef node : sim.getNodes()) {
            sendNodeScheduled(serviceType, label, node.getNodeId(), now, trackResend);
        }
    }

    /** 画像模式的传输层 nodeId 取首个业务节点；否则回退配置 nodeId。 */
    private String transportNodeId() {
        DeviceSimRuntime sim = GatewayVirtualProfile.boundRuntime();
        if (sim != null && !sim.getNodes().isEmpty()) {
            return sim.getNodes().get(0).getNodeId();
        }
        return GatewayVirtualProfile.nodeId(config.getNodeId());
    }

    void sendNodeScheduled(int serviceType, String label, String nodeId, long now, boolean trackResend) {
        int sequence = cycle.incrementAndGet();
        try {
            byte[] serviceData = codec.encode(serviceType, scheduledServiceData(serviceType, nodeId));
            int messageId = nextMessageId();
            int eventId = nextEventId();
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(),
                    nodeId, serviceType, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, messageId,
                    tokenSupplier.get(), serviceData);
            connection.send(payload);
            if (trackResend) {
                resendQueue.track(messageId, eventId, serviceType, payload, now);
            }
            if (serviceType == HEARTBEAT_SERVICE_TYPE) {
                heartbeatCount.incrementAndGet();
            } else if (serviceType == SENSOR_DATA_SERVICE_TYPE) {
                sensorCount.incrementAndGet();
            } else if (serviceType == DEVICE_STATUS_SERVICE_TYPE) {
                deviceStatusCount.incrementAndGet();
            }
            log.info("uplink schedule #{}: type={} (0x{}) {} sent messageId={} eventId={} pending={}",
                    sequence, serviceType, String.format("%02X", serviceType), label,
                    messageId, eventId, resendQueue.size());
        } catch (RuntimeException | IOException e) {
            log.warn("uplink schedule #{} type={} (0x{}) {} failed: {}",
                    sequence, serviceType, String.format("%02X", serviceType), label, e.getMessage());
        }
    }

    private JsonNode scheduledServiceData(int serviceType, String nodeId) {
        switch (serviceType) {
            case SENSOR_DATA_SERVICE_TYPE:
                return GatewayVirtualProfile.sensorDataReport(codec, nodeId);
            case DEVICE_STATUS_SERVICE_TYPE:
                return GatewayVirtualProfile.deviceStatusReport(codec, nodeId);
            default:
                return codec.sample(serviceType);
        }
    }

    int nextMessageId() {
        return nextId(messageSequence);
    }

    int nextEventId() {
        return nextId(eventSequence);
    }

    /** 进程启动时取随机正整数，避免固定 1000/2000 起点；范围 1..Integer.MAX_VALUE-1。 */
    static int randomId() {
        return RANDOM.nextInt(Integer.MAX_VALUE - ID_MIN) + ID_MIN;
    }

    /** 随机步长递增：保留唯一性与 ACK 关联，同时避免连续 +1 的可预测序列。 */
    private static int nextId(AtomicInteger sequence) {
        int id = sequence.get();
        if (id < ID_MIN) {
            id = randomId();
        }
        long next = (long) id + 1L + RANDOM.nextInt(ID_STEP_MAX);
        if (next > Integer.MAX_VALUE - ID_MIN) {
            next = ID_MIN + RANDOM.nextInt(ID_STEP_MAX);
        }
        sequence.set((int) next);
        return id;
    }

    public int getCycleCount() {
        return cycle.get();
    }

    public int getHeartbeatCount() {
        return heartbeatCount.get();
    }

    public int getSensorCount() {
        return sensorCount.get();
    }

    public int getDeviceStatusCount() {
        return deviceStatusCount.get();
    }
}
