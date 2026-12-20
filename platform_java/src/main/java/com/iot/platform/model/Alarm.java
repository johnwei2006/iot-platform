package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/**
 * 告警兼容实体：物理表为 sys_message。
 * status 由 resolved_at 派生，read_at 仍只表示站内信已读，与告警恢复状态无关。
 */
@TableName("sys_message")
public class Alarm {

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    /** 接收用户；告警恢复状态与之无关。必须随查询载入，避免 resolve 时覆盖归属。 */
    @TableField("user_id")
    private String userId;
    @TableField("type")
    private String type;
    @TableField("ref_id")
    private String refId;
    @TableField("device_id")
    private String deviceId;
    @TableField("rule")
    private String rule;
    /** 级别：INFO / WARN / ERROR */
    @TableField("level")
    private String level;
    /** 告警标题对应 sys_message.title（非空）。 */
    @TableField("title")
    private String title;
    /** 告警正文对应 sys_message.content。 */
    @TableField("content")
    private String message;
    /** OPEN / RESOLVED，由 resolvedAt 派生，不落库。 */
    @TableField(exist = false)
    private String status;
    @TableField("created_at")
    private Date createdAt;
    @TableField("resolved_at")
    private Date resolvedAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public String getRefId() { return refId; }
    public void setRefId(String refId) { this.refId = refId; }
    public String getDeviceId() { return deviceId; }
    public void setDeviceId(String deviceId) { this.deviceId = deviceId; }
    public String getRule() { return rule; }
    public void setRule(String rule) { this.rule = rule; }
    public String getLevel() { return level; }
    public void setLevel(String level) { this.level = level; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }
    public Date getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(Date resolvedAt) { this.resolvedAt = resolvedAt; }
}
