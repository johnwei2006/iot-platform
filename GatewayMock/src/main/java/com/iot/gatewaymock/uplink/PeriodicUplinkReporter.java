package com.iot.gatewaymock.uplink;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.iot.gatewaymock.codec.GatewayFrameCodec;
import com.iot.gatewaymock.codec.ProtocolCodec;
import com.iot.gatewaymock.codec.ServiceCase;
import com.iot.gatewaymock.config.GatewayConfig;
import com.iot.gatewaymock.net.GatewayConnection;
import com.iot.gatewaymock.uplink.UplinkResendQueue.PendingUplink;

/** 常驻周期上报：每轮遍历全部 37 类协议，并驱动待确认上行的重发。 */
public final class PeriodicUplinkReporter {

    private static final Logger log = LoggerFactory.getLogger(PeriodicUplinkReporter.class);
    private static final byte[] UNSUPPORTED_RAW = { 1, 2, 3 };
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

    private volatile boolean running;
    private volatile long lastReportMs;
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

    public void start() {
        if (running) {
            return;
        }
        running = true;
        lastReportMs = System.currentTimeMillis();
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
            if (canSend.getAsBoolean()) {
                resendDue(now);
                if (now - lastReportMs >= config.getReportIntervalMs()) {
                    reportCycle(now);
                    lastReportMs = now;
                }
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

    private void reportCycle(long now) {
        int sequence = cycle.incrementAndGet();
        List<ServiceCase> cases = codec.allCases();
        int sent = 0;
        int failed = 0;
        for (ServiceCase testCase : cases) {
            int serviceType = testCase.getServiceType();
            try {
                byte[] serviceData = testCase.isUnsupported()
                        ? UNSUPPORTED_RAW
                        : codec.encode(serviceType, testCase.getSample());
                int messageId = messageSequence.getAndIncrement();
                int eventId = eventSequence.getAndIncrement();
                byte[] payload = GatewayFrameCodec.buildPayload(config.getDeviceId(),
                        config.getNodeId(), serviceType, GatewayFrameCodec.SERVICE_VERSION,
                        ProtocolCodec.ENCODING_BINARY, ProtocolCodec.PROTOCOL_VERSION_1,
                        ProtocolCodec.ENCRYPTION_NONE, eventId, messageId,
                        tokenSupplier.get(), serviceData);
                connection.send(payload);
                resendQueue.track(messageId, serviceType, payload, now);
                sent++;
            } catch (RuntimeException | IOException e) {
                failed++;
                log.warn("uplink cycle {} type={} (0x{}) {} failed: {}",
                        sequence, serviceType, String.format("%02X", serviceType),
                        testCase.getName(), e.getMessage());
            }
        }
        log.info("uplink cycle #{}: sent={} failed={} pending={}",
                sequence, sent, failed, resendQueue.size());
    }

    public int getCycleCount() {
        return cycle.get();
    }
}
