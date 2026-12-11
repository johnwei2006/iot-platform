package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 网关归属绑定事件（扫码绑定 / 管理端绑定后落库）。 */
@TableName("iot_gateway_bind_log")
public class GatewayBindLog {

    public static final String ACTION_BIND = "BIND";
    /** 操作者类型：USER=机构用户（账密登录）绑定；WECHAT=微信扫码开通绑定 */
    public static final String OPERATOR_USER = "USER";
    public static final String OPERATOR_WECHAT = "WECHAT";

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    @TableField("gateway_id")
    private String gatewayId;
    @TableField("gateway_code")
    private String gatewayCode;
    /** 目前仅 BIND；预留 UNBIND */
    @TableField("action")
    private String action;
    @TableField("org_code")
    private String orgCode;
    /** USER / WECHAT */
    @TableField("operator_type")
    private String operatorType;
    /** userId 或 openid */
    @TableField("operator_id")
    private String operatorId;
    @TableField("created_at")
    private Date createdAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getGatewayId() { return gatewayId; }
    public void setGatewayId(String gatewayId) { this.gatewayId = gatewayId; }
    public String getGatewayCode() { return gatewayCode; }
    public void setGatewayCode(String gatewayCode) { this.gatewayCode = gatewayCode; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getOrgCode() { return orgCode; }
    public void setOrgCode(String orgCode) { this.orgCode = orgCode; }
    public String getOperatorType() { return operatorType; }
    public void setOperatorType(String operatorType) { this.operatorType = operatorType; }
    public String getOperatorId() { return operatorId; }
    public void setOperatorId(String operatorId) { this.operatorId = operatorId; }
    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }
}
