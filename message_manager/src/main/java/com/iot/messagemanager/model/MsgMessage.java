package com.iot.messagemanager.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("msg_message")
public class MsgMessage {
    @TableId(value = "id", type = IdType.NONE)
    private String id;
    @TableField("product_code")
    private String productCode;
    @TableField("biz_type")
    private String bizType;
    @TableField("biz_id")
    private String bizId;
    private String title;
    private String content;
    @TableField("template_code")
    private String templateCode;
    @TableField("template_params")
    private String templateParams;
    @TableField("send_time")
    private LocalDateTime sendTime;
    private String status;
    @TableField("org_code")
    private String orgCode;
    private String creator;
    @TableField("idempotency_key")
    private String idempotencyKey;
    @TableField("created_at")
    private LocalDateTime createdAt;
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
