package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 传感器配置当前态（0x10 上报）。 */
@TableName("iot_sensor_config")
public class SensorConfig {

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    @TableField("gateway_code")
    private String gatewayCode;
    @TableField("node_id")
    private String nodeId;
    private Integer channel;
    @TableField("sensor_code")
    private String sensorCode;
    @TableField("sensor_type")
    private String sensorType;
    @TableField("read_hex")
    private String readHex;
    private Integer result;
    @TableField("config_time")
    private Date configTime;
    @TableField("reported_at")
    private Date reportedAt;
    @TableField("created_at")
    private Date createdAt;
    @TableField("updated_at")
    private Date updatedAt;
    private String payload;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getGatewayCode() { return gatewayCode; }
    public void setGatewayCode(String gatewayCode) { this.gatewayCode = gatewayCode; }
    public String getNodeId() { return nodeId; }
    public void setNodeId(String nodeId) { this.nodeId = nodeId; }
    public Integer getChannel() { return channel; }
    public void setChannel(Integer channel) { this.channel = channel; }
    public String getSensorCode() { return sensorCode; }
    public void setSensorCode(String sensorCode) { this.sensorCode = sensorCode; }
    public String getSensorType() { return sensorType; }
    public void setSensorType(String sensorType) { this.sensorType = sensorType; }
    public String getReadHex() { return readHex; }
    public void setReadHex(String readHex) { this.readHex = readHex; }
    public Integer getResult() { return result; }
    public void setResult(Integer result) { this.result = result; }
    public Date getConfigTime() { return configTime; }
    public void setConfigTime(Date configTime) { this.configTime = configTime; }
    public Date getReportedAt() { return reportedAt; }
    public void setReportedAt(Date reportedAt) { this.reportedAt = reportedAt; }
    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }
    public Date getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Date updatedAt) { this.updatedAt = updatedAt; }
    public String getPayload() { return payload; }
    public void setPayload(String payload) { this.payload = payload; }
}
