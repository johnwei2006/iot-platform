package com.iot.admin.audit;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 管理端写操作审计记录（含微信扫码开通等公开端点的关键动作）。 */
@TableName("sys_admin_audit_log")
public class AdminAuditLog {

    @TableId(value = "id", type = IdType.NONE)
    private String id;

    /** 操作者：登录用户 userId 或 wechat:<脱敏openid> */
    private String actor;
    private String action;
    private String target;
    private String detail;
    private String method;
    private String path;
    private String result;

    /** 写库时间 */
    private Date createdAt = new Date();

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getActor() { return actor; }
    public void setActor(String actor) { this.actor = actor; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = target; }
    public String getDetail() { return detail; }
    public void setDetail(String detail) { this.detail = detail; }
    public String getMethod() { return method; }
    public void setMethod(String method) { this.method = method; }
    public String getPath() { return path; }
    public void setPath(String path) { this.path = path; }
    public String getResult() { return result; }
    public void setResult(String result) { this.result = result; }
    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }
}
