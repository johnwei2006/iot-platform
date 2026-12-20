package com.iot.api.message;

import lombok.Data;

import java.time.LocalDateTime;

/** 单渠道投递结果。 */
@Data
public class DeliveryVO {
    private String id;
    private String channel;
    private String status;
    private String providerMsgId;
    private LocalDateTime sentAt;
    private LocalDateTime readAt;
    private String failReason;
}
