package com.iot.gatewaymock;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.iot.gatewaymock.codec.GatewayFrameCodec;
import com.iot.gatewaymock.codec.ProtocolCodec;
import com.iot.gatewaymock.config.GatewayConfig;
import com.iot.gatewaymock.flow.LocalFlowRunner;
import com.iot.gatewaymock.fault.FaultScheduler;
import com.iot.gatewaymock.model.DeviceSimRuntime;
import com.iot.gatewaymock.model.GatewayVirtualProfile;
import com.iot.gatewaymock.net.DownlinkReceiver;
import com.iot.gatewaymock.net.GatewayAuthenticator;
import com.iot.gatewaymock.net.GatewayTcpClient;
import com.iot.gatewaymock.state.GatewayState;
import com.iot.gatewaymock.state.GatewayStateMachine;
import com.iot.gatewaymock.uplink.PeriodicUplinkReporter;
import com.iot.gatewaymock.uplink.UplinkResendQueue;

/** 常驻网关模拟器入口：连接/认证/周期上报/下行 ACK/重连，Ctrl+C 优雅退出。 */
public final class GatewayMockApplication {

    private static final Logger log = LoggerFactory.getLogger(GatewayMockApplication.class);
    private static final long CONNECT_RETRY_TICK_MS = 500L;

    private GatewayMockApplication() {
    }

    public static void main(String[] args) {
        GatewayConfig config;
        try {
            config = GatewayConfig.parse(args);
        } catch (RuntimeException e) {
            System.err.println("invalid arguments: " + e.getMessage());
            System.err.println(GatewayConfig.usage());
            return;
        }
        if (config.isHelp()) {
            System.out.println(GatewayConfig.usage());
            return;
        }
        if (config.isFlow()) {
            if (config.getMasterToken() == null && config.getAuthSecret() == null) {
                config.setMasterToken("MST1");
            }
            ProtocolCodec codec = new ProtocolCodec();
            if (codec.size() != 38) {
                throw new IllegalStateException("expected 38 protocols but schema has " + codec.size());
            }
            LocalFlowRunner.run(config, codec);
            return;
        }
        try {
            config.validate();
        } catch (IllegalArgumentException e) {
            System.err.println("invalid configuration: " + e.getMessage());
            return;
        }

        ProtocolCodec codec = new ProtocolCodec();
        if (codec.size() != 38) {
            throw new IllegalStateException("expected 38 protocols but schema has " + codec.size());
        }

        // --profile：加载 JSON 画像运行时；未显式传 --device-id/--node-id 时取画像值。
        if (config.getProfilePath() != null) {
            DeviceSimRuntime sim;
            try {
                sim = DeviceSimRuntime.load(config.getProfilePath());
            } catch (Exception e) {
                System.err.println("invalid profile: " + e.getMessage());
                return;
            }
            GatewayVirtualProfile.bindRuntime(sim);
            if (!config.isDeviceIdExplicit()) {
                config.setDeviceId(sim.getGatewayId());
            }
            if (!config.isNodeIdExplicit()) {
                config.setNodeId(sim.getNodes().get(0).getNodeId());
            }
            log.info("device profile loaded: path={} gateway={} nodes={} sensors={} devices={}",
                    config.getProfilePath(), sim.getGatewayId(), sim.getNodes().size(),
                    sim.sensorCount(), sim.deviceCount());
        }

        FaultScheduler faultScheduler = new FaultScheduler(System.currentTimeMillis(),
                config.getFaultDropAfterSec(), config.getFaultDropDurationSec(),
                config.getFaultDropPeriodSec());

        GatewayTcpClient client = new GatewayTcpClient(config, codec);
        GatewayStateMachine stateMachine = new GatewayStateMachine(config);
        GatewayAuthenticator authenticator = new GatewayAuthenticator(config);
        UplinkResendQueue resendQueue = new UplinkResendQueue(config);
        AtomicReference<byte[]> token = new AtomicReference<>(new byte[GatewayFrameCodec.TOKEN_LENGTH]);
        AtomicBoolean running = new AtomicBoolean(true);
        AtomicBoolean linkBroken = new AtomicBoolean();
        AtomicBoolean reauthRequested = new AtomicBoolean();

        PeriodicUplinkReporter reporter = new PeriodicUplinkReporter(config, codec, client,
                token::get, resendQueue, () -> stateMachine.is(GatewayState.ONLINE));

        DownlinkReceiver receiver = new DownlinkReceiver(config, client, codec, token::get, resendQueue);
        receiver.setAckListener(new DownlinkReceiver.AckListener() {
            @Override public void onAck(int messageId) { resendQueue.ack(messageId); }
            @Override public void onNak(int code) { log.warn("NAK code={} clears no pending uplinks", code); }
            @Override public void onAuthRequired() {
                reauthRequested.set(true);
                log.warn("re-authentication requested by NAK");
            }
        });
        receiver.setRebootListener((eventId, messageId, downlink) -> {
            int appType = downlink == null ? 1 : downlink.path("appType").asInt(1);
            int action = downlink == null ? 1 : downlink.path("action").asInt(1);
            log.info("gateway reboot command applied: eventId={} messageId={} appType={} action={}",
                    eventId, messageId, appType, action);
            Thread reboot = new Thread(() -> {
                try {
                    Thread.sleep(200L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                reporter.stop();
                resendQueue.clear();
                client.close();
                linkBroken.set(true);
                log.info("gateway reboot completed, reconnecting");
            }, "gateway-mock-reboot");
            reboot.setDaemon(true);
            reboot.start();
        });
        client.addListener(receiver);
        client.setLinkListener(() -> linkBroken.set(true));

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            running.set(false);
            reporter.stop();
            client.close();
            try {
                stateMachine.transition(GatewayState.OFFLINE);
            } catch (IllegalStateException ignored) {
                // 终态无需再迁移
            }
            log.info("gateway mock stopped, sent={} received={}",
                    client.getSentCount(), client.getReceiveCount());
        }, "gateway-mock-shutdown"));

        log.info("gateway mock starting: {}:{} device={} node={} heartbeat={}ms sensor={}ms device-status={}ms auth={}",
                config.getHost(), config.getPort(), config.getDeviceId(), config.getNodeId(),
                config.getHeartbeatIntervalMs(), config.getSensorIntervalMs(),
                config.getDeviceStatusIntervalMs(),
                config.getMasterToken() != null ? "master-token" : "pre-shared-key");

        while (running.get()) {
            try {
                long now = System.currentTimeMillis();
                if (faultScheduler.shouldDisconnect(now) && client.isConnected()) {
                    log.warn("fault injection: simulating LTE drop");
                    client.close();
                    linkBroken.set(true);
                }
                if (reauthRequested.compareAndSet(true, false) && client.isConnected()) {
                    client.close();
                    linkBroken.set(true);
                }
                if (faultScheduler.inDropWindow(now)) {
                    // 断连窗口内禁止重连，保持 RECONNECTING
                    if (stateMachine.is(GatewayState.ONLINE)) {
                        stateMachine.transition(GatewayState.RECONNECTING);
                    }
                } else if (!client.isConnected()) {
                    ensureConnecting(stateMachine);
                    client.connect();
                    stateMachine.transition(GatewayState.AUTHENTICATING);
                    token.set(authenticator.authenticate(client));
                    stateMachine.transition(GatewayState.ONLINE);
                    linkBroken.set(false);
                    reporter.start();
                    reporter.sendTimeSyncRequest();
                    log.info("online, scheduled uplink: 0x01 heartbeat every {}ms, "
                                    + "0x18 sensor every {}ms, 0x1A device status every {}ms; "
                                    + "other business periodic uplink disabled; pending={}",
                            config.getHeartbeatIntervalMs(), config.getSensorIntervalMs(),
                            config.getDeviceStatusIntervalMs(), resendQueue.size());
                } else if (linkBroken.getAndSet(false)) {
                    client.close();
                    stateMachine.transition(GatewayState.RECONNECTING);
                }
                Thread.sleep(CONNECT_RETRY_TICK_MS);
            } catch (Exception e) {
                log.warn("session failed: {}", e.getMessage());
                client.close();
                if (stateMachine.is(GatewayState.CONNECTING)
                        || stateMachine.is(GatewayState.AUTHENTICATING)
                        || stateMachine.is(GatewayState.ONLINE)) {
                    stateMachine.transition(GatewayState.RECONNECTING);
                }
                long backoff = stateMachine.backoffMs(Math.max(0,
                        stateMachine.getFailedAttempts() - 1));
                log.info("reconnect in {}ms", backoff);
                try {
                    Thread.sleep(backoff);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
    }

    private static void ensureConnecting(GatewayStateMachine stateMachine) {
        if (stateMachine.is(GatewayState.ONLINE)) {
            stateMachine.transition(GatewayState.RECONNECTING);
        }
        if (stateMachine.is(GatewayState.RECONNECTING)
                || stateMachine.is(GatewayState.DISCONNECTED)) {
            stateMachine.transition(GatewayState.CONNECTING);
        }
    }
}
