package com.iot.gatewaymock.state;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import com.iot.gatewaymock.config.GatewayConfig;

public class GatewayStateMachineTest {

    @Test
    public void followsConnectAuthOnlineReconnectOfflinePath() {
        GatewayStateMachine machine = new GatewayStateMachine(new GatewayConfig());
        assertEquals(GatewayState.DISCONNECTED, machine.getState());

        machine.transition(GatewayState.CONNECTING);
        machine.transition(GatewayState.AUTHENTICATING);
        machine.transition(GatewayState.ONLINE);
        assertEquals(GatewayState.ONLINE, machine.getState());
        assertEquals(0, machine.getFailedAttempts());

        machine.transition(GatewayState.RECONNECTING);
        machine.transition(GatewayState.CONNECTING);
        machine.transition(GatewayState.OFFLINE);
        assertEquals(GatewayState.OFFLINE, machine.getState());
    }

    @Test
    public void rejectsIllegalTransition() {
        GatewayStateMachine machine = new GatewayStateMachine(new GatewayConfig());
        machine.transition(GatewayState.CONNECTING);
        assertThrows(IllegalStateException.class,
                () -> machine.transition(GatewayState.ONLINE));
    }

    @Test
    public void backoffIsExponentialAndCapped() {
        GatewayConfig config = new GatewayConfig();
        config.setReconnectBaseMs(1_000);
        config.setReconnectMaxMs(8_000);
        GatewayStateMachine machine = new GatewayStateMachine(config);

        assertEquals(1_000, machine.backoffMs(0));
        assertEquals(2_000, machine.backoffMs(1));
        assertEquals(4_000, machine.backoffMs(2));
        assertEquals(8_000, machine.backoffMs(3));
        assertEquals(8_000, machine.backoffMs(10));
    }
}
