package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 控制设备配置当前态（0x14 上报）。 */
@TableName("iot_device_config")
public class DeviceConfig {

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    @TableField("gateway_code")
    private String gatewayCode;
    @TableField("node_id")
    private String nodeId;
    private Integer channel;
    @TableField("device_code")
    private String deviceCode;
    @TableField("switch_type")
    private Integer switchType;
    @TableField("device_type")
    private Integer deviceType;
    @TableField("on_hex")
    private String onHex;
    @TableField("off_hex")
    private String offHex;
    @TableField("set_hex")
    private String setHex;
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
    public String getDeviceCode() { return deviceCode; }
    public void setDeviceCode(String deviceCode) { this.deviceCode = deviceCode; }
    public Integer getSwitchType() { return switchType; }
    public void setSwitchType(Integer switchType) { this.switchType = switchType; }
    public Integer getDeviceType() { return deviceType; }
    public void setDeviceType(Integer deviceType) { this.deviceType = deviceType; }
    public String getOnHex() { return onHex; }
    public void setOnHex(String onHex) { this.onHex = onHex; }
    public String getOffHex() { return offHex; }
    public void setOffHex(String offHex) { this.offHex = offHex; }
    public String getSetHex() { return setHex; }
    public void setSetHex(String setHex) { this.setHex = setHex; }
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
