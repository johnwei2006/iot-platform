package com.iot.messagemanager.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** Web 站内信收件箱（sys_message），由 WEB 渠道写入。 */
@Data
@TableName("sys_message")
public class SysMessage {
    @TableId(value = "id", type = IdType.NONE)
    private String id;
    @TableField("user_id")
    private String userId;
    private String type;
    @TableField("ref_id")
    private String refId;
    private String title;
    private String content;
    @TableField("read_at")
    private LocalDateTime readAt;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
