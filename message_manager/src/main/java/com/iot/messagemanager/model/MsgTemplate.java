package com.iot.messagemanager.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("msg_template")
public class MsgTemplate {
    @TableId(value = "id", type = IdType.NONE)
    private String id;
    private String code;
    private String channel;
    @TableField("provider_template_id")
    private String providerTemplateId;
    @TableField("content_template")
    private String contentTemplate;
    @TableField("param_schema")
    private String paramSchema;
    private Boolean enabled;
    @TableField("org_code")
    private String orgCode;
    @TableField("created_at")
    private LocalDateTime createdAt;
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
