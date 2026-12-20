package com.iot.messagemanager.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("msg_channel_config")
public class MsgChannelConfig {
    @TableId(value = "id", type = IdType.NONE)
    private String id;
    private String channel;
    @TableField("app_id")
    private String appId;
    @TableField("secret_ref")
    private String secretRef;
    private Boolean enabled;
    @TableField("rate_limit")
    private Integer rateLimit;
    @TableField("retry_policy")
    private String retryPolicy;
    @TableField("org_code")
    private String orgCode;
    @TableField("created_at")
    private LocalDateTime createdAt;
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
