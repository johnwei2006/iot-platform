package com.iot.gatewaymock.uplink;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.iot.gatewaymock.codec.GatewayFrameCodec;
import com.iot.gatewaymock.codec.ProtocolCodec;
import com.iot.gatewaymock.config.GatewayConfig;
import com.iot.gatewaymock.net.GatewayConnection;
import com.iot.gatewaymock.uplink.UplinkResendQueue.PendingUplink;

/** 常驻周期上报：心跳与传感器数据各自计时，其它业务报文不再周期发送。 */
public final class PeriodicUplinkReporter {

    private static final Logger log = LoggerFactory.getLogger(PeriodicUplinkReporter.class);

    public static final int HEARTBEAT_SERVICE_TYPE = 0x01;
    public static final int SENSOR_DATA_SERVICE_TYPE = 0x18;

    private static final List<Integer> SCHEDULED_SERVICE_TYPES = Collections.unmodifiableList(
            Arrays.asList(HEARTBEAT_SERVICE_TYPE, SENSOR_DATA_SERVICE_TYPE));
    private static final long TICK_MS = 1_000L;

    private final GatewayConfig config;
    private final ProtocolCodec codec;
    private final GatewayConnection connection;
    private final Supplier<byte[]> tokenSupplier;
    private final UplinkResendQueue resendQueue;
    private final BooleanSupplier canSend;

    private final AtomicInteger messageSequence = new AtomicInteger(1_000);
    private final AtomicInteger eventSequence = new AtomicInteger(2_000);
    private final AtomicInteger cycle = new AtomicInteger();
    private final AtomicInteger heartbeatCount = new AtomicInteger();
    private final AtomicInteger sensorCount = new AtomicInteger();

    private volatile boolean running;
    private volatile long lastHeartbeatMs;
    private volatile long lastSensorMs;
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

    /** 周期上报只允许心跳(0x01)与传感器数据(0x18)。 */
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
                sendScheduled(SENSOR_DATA_SERVICE_TYPE, "sensor data", now, true);
                lastSensorMs = now;
            }
        }
    }

    private void resendDue(long now) {
        List<PendingUplink> due = resendQueue.due(now);
        for (PendingUplink entry : due) {
            try {
                connection.send(entry.getPayload());
                log.info("resend uplink messageId={} type={} (0x{}) attempt={}",
                        entry.getMessageId(), entry.getServiceType(),
                        String.format("%02X", entry.getServiceType()), entry.getResendCount());
            } catch (IOException e) {
                log.warn("resend failed messageId={}: {}", entry.getMessageId(), e.getMessage());
            }
        }
    }

    private void sendScheduled(int serviceType, String label, long now, boolean trackResend) {
        int sequence = cycle.incrementAndGet();
        try {
            byte[] serviceData = codec.encode(serviceType, codec.sample(serviceType));
            int messageId = messageSequence.getAndIncrement();
            int eventId = eventSequence.getAndIncrement();
            byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(),
                    config.getNodeId(), serviceType, GatewayFrameCodec.SERVICE_VERSION,
                    ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                    ProtocolCodec.ENCRYPTION_NONE, eventId, messageId,
                    tokenSupplier.get(), serviceData);
            connection.send(payload);
            if (trackResend) {
                resendQueue.track(messageId, serviceType, payload, now);
            }
            if (serviceType == HEARTBEAT_SERVICE_TYPE) {
                heartbeatCount.incrementAndGet();
            } else if (serviceType == SENSOR_DATA_SERVICE_TYPE) {
                sensorCount.incrementAndGet();
            }
            log.info("uplink schedule #{}: type={} (0x{}) {} sent messageId={} pending={}",
                    sequence, serviceType, String.format("%02X", serviceType), label,
                    messageId, resendQueue.size());
        } catch (RuntimeException | IOException e) {
            log.warn("uplink schedule #{} type={} (0x{}) {} failed: {}",
                    sequence, serviceType, String.format("%02X", serviceType), label, e.getMessage());
        }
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
}
