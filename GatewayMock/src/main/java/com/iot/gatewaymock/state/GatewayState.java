package com.iot.gatewaymock.state;

/** 网关模拟器连接状态。 */
public enum GatewayState {
    DISCONNECTED,
    CONNECTING,
    AUTHENTICATING,
    ONLINE,
    RECONNECTING,
    OFFLINE
}
