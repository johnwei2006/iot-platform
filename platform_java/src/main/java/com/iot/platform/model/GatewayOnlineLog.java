package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 网关 TCP 上下线历史（由 ProxyTcp 连接事件经 MQ 落库）。 */
@TableName("iot_gateway_online_log")
public class GatewayOnlineLog {

    public static final String EVENT_ONLINE = "ONLINE";
    public static final String EVENT_OFFLINE = "OFFLINE";
    public static final String CONNECT_FIRST = "FIRST";
    public static final String CONNECT_RECONNECT = "RECONNECT";

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    @TableField("gateway_code")
    private String gatewayCode;
    /** ONLINE / OFFLINE */
    @TableField("event_type")
    private String eventType;
    /** FIRST / RECONNECT（仅 ONLINE 事件） */
    @TableField("connect_type")
    private String connectType;
    @TableField("ip")
    private String ip;
    @TableField("port")
    private Integer port;
    @TableField("event_time")
    private Date eventTime;
    @TableField("created_at")
    private Date createdAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getGatewayCode() { return gatewayCode; }
    public void setGatewayCode(String gatewayCode) { this.gatewayCode = gatewayCode; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public String getConnectType() { return connectType; }
    public void setConnectType(String connectType) { this.connectType = connectType; }
    public String getIp() { return ip; }
    public void setIp(String ip) { this.ip = ip; }
    public Integer getPort() { return port; }
    public void setPort(Integer port) { this.port = port; }
    public Date getEventTime() { return eventTime; }
    public void setEventTime(Date eventTime) { this.eventTime = eventTime; }
    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }
}
