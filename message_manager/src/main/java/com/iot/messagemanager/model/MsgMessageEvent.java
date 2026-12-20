package com.iot.messagemanager.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("msg_message_event")
public class MsgMessageEvent {
    @TableId(value = "id", type = IdType.NONE)
    private String id;
    @TableField("message_id")
    private String messageId;
    @TableField("delivery_id")
    private String deliveryId;
    @TableField("from_status")
    private String fromStatus;
    @TableField("to_status")
    private String toStatus;
    private String operator;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
