package com.iot.gatewaymock.config;

/** 设备控制(0x19)反馈故障注入模式。 */
public enum FaultControlMode {
    /** 正常回 0x1A。 */
    NONE,
    /** 不回 0x1A，平台 ControlLog 走 TIMEOUT。 */
    NO_RESPONSE,
    /** 回 0x1A 但 channelResult 为失败码，平台 ControlLog 走 FAILED。 */
    FAIL
}
