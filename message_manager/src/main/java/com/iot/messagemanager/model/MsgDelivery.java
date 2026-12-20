package com.iot.messagemanager.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("msg_delivery")
public class MsgDelivery {
    @TableId(value = "id", type = IdType.NONE)
    private String id;
    @TableField("message_id")
    private String messageId;
    @TableField("receiver_id")
    private String receiverId;
    private String channel;
    @TableField("template_id")
    private String templateId;
    private String payload;
    private String status;
    private Integer attempts;
    @TableField("provider_msg_id")
    private String providerMsgId;
    @TableField("sent_at")
    private LocalDateTime sentAt;
    @TableField("delivered_at")
    private LocalDateTime deliveredAt;
    @TableField("read_at")
    private LocalDateTime readAt;
    @TableField("fail_reason")
    private String failReason;
    @TableField("next_retry_at")
    private LocalDateTime nextRetryAt;
    @TableField("created_at")
    private LocalDateTime createdAt;
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
