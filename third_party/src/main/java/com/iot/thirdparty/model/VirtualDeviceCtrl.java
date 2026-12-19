package com.iot.thirdparty.model;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 虚拟控制设备（iot_device_ctrl，仅自动建档所需字段）。 */
@TableName("iot_device_ctrl")
public class VirtualDeviceCtrl {

    @TableId(value = "id")
    private String id;
    @TableField("device_code")
    private String deviceCode;
    @TableField("device_name")
    private String deviceName;
    @TableField("node_code")
    private String nodeCode;
    private String channel;
    private Integer online;
    @TableField("create_time")
    private Date createTime;
    @TableField("is_deleted")
    private Integer isDeleted;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getDeviceCode() { return deviceCode; }
    public void setDeviceCode(String deviceCode) { this.deviceCode = deviceCode; }
    public String getDeviceName() { return deviceName; }
    public void setDeviceName(String deviceName) { this.deviceName = deviceName; }
    public String getNodeCode() { return nodeCode; }
    public void setNodeCode(String nodeCode) { this.nodeCode = nodeCode; }
    public String getChannel() { return channel; }
    public void setChannel(String channel) { this.channel = channel; }
    public Integer getOnline() { return online; }
    public void setOnline(Integer online) { this.online = online; }
    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
    public Integer getIsDeleted() { return isDeleted; }
    public void setIsDeleted(Integer isDeleted) { this.isDeleted = isDeleted; }
}
