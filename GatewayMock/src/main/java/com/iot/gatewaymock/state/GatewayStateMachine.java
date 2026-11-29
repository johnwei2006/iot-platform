package com.iot.gatewaymock.state;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.iot.gatewaymock.config.GatewayConfig;

/** 状态流转与指数退避；非法流转直接拒绝并告警。 */
public final class GatewayStateMachine {

    private static final Logger log = LoggerFactory.getLogger(GatewayStateMachine.class);

    private static final Map<GatewayState, Set<GatewayState>> ALLOWED = new EnumMap<>(GatewayState.class);
    static {
        ALLOWED.put(GatewayState.DISCONNECTED,
                Set.of(GatewayState.CONNECTING, GatewayState.OFFLINE));
        ALLOWED.put(GatewayState.CONNECTING,
                Set.of(GatewayState.AUTHENTICATING, GatewayState.RECONNECTING, GatewayState.OFFLINE));
        ALLOWED.put(GatewayState.AUTHENTICATING,
                Set.of(GatewayState.ONLINE, GatewayState.RECONNECTING, GatewayState.OFFLINE));
        ALLOWED.put(GatewayState.ONLINE,
                Set.of(GatewayState.RECONNECTING, GatewayState.OFFLINE));
        ALLOWED.put(GatewayState.RECONNECTING,
                Set.of(GatewayState.CONNECTING, GatewayState.OFFLINE));
        ALLOWED.put(GatewayState.OFFLINE, Set.of());
    }

    private final GatewayConfig config;
    private volatile GatewayState state = GatewayState.DISCONNECTED;
    private volatile int failedAttempts;

    public GatewayStateMachine(GatewayConfig config) {
        this.config = config;
    }

    public GatewayState getState() {
        return state;
    }

    public boolean is(GatewayState expected) {
        return state == expected;
    }

    public synchronized void transition(GatewayState next) {
        if (state == next) {
            return;
        }
        if (!ALLOWED.get(state).contains(next)) {
            throw new IllegalStateException("illegal state transition: " + state + " -> " + next);
        }
        log.info("gateway state: {} -> {}", state, next);
        state = next;
        if (next == GatewayState.ONLINE) {
            failedAttempts = 0;
        } else if (next == GatewayState.RECONNECTING) {
            failedAttempts++;
        }
    }

    /** 第 N 次重连的退避（指数增长，带上限），N 从 0 开始。 */
    public long backoffMs(int attempt) {
        long base = config.getReconnectBaseMs();
        long cap = config.getReconnectMaxMs();
        long value = base;
        for (int i = 0; i < attempt && value < cap; i++) {
            value = Math.min(cap, value * 2);
        }
        return value;
    }

    public int getFailedAttempts() {
        return failedAttempts;
    }
}
