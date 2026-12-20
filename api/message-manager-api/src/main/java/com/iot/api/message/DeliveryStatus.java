package com.iot.api.message;

/** 单渠道投递状态。 */
public enum DeliveryStatus {
    PENDING,
    QUEUED,
    SENT,
    DELIVERED,
    READ,
    FAILED,
    EXPIRED
}
