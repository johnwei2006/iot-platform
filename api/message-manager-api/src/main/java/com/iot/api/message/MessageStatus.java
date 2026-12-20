package com.iot.api.message;

/** 消息主记录状态。 */
public enum MessageStatus {
    CREATED,
    SCHEDULED,
    SENDING,
    SENT,
    PARTIAL,
    FAILED,
    CANCELLED
}
