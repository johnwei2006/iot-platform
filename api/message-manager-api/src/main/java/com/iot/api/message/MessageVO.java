package com.iot.api.message;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/** 消息查询结果。 */
@Data
public class MessageVO {
    private String messageId;
    private String status;
    private String productCode;
    private String bizType;
    private String bizId;
    private String title;
    private String content;
    private LocalDateTime sendTime;
    private LocalDateTime createdAt;
    private List<DeliveryVO> deliveries;
}
