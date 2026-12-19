package com.iot.thirdparty.model;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 虚拟传感器（iot_sensor，仅自动建档所需字段）。 */
@TableName("iot_sensor")
public class VirtualSensor {

    @TableId(value = "id")
    private String id;
    @TableField("sensor_code")
    private String sensorCode;
    @TableField("sensor_name")
    private String sensorName;
    @TableField("node_code")
    private String nodeCode;
    @TableField("sensor_class_type")
    private String sensorClassType;
    private String unit;
    private String channel;
    @TableField("create_time")
    private Date createTime;
    @TableField("is_deleted")
    private Integer isDeleted;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getSensorCode() { return sensorCode; }
    public void setSensorCode(String sensorCode) { this.sensorCode = sensorCode; }
    public String getSensorName() { return sensorName; }
    public void setSensorName(String sensorName) { this.sensorName = sensorName; }
    public String getNodeCode() { return nodeCode; }
    public void setNodeCode(String nodeCode) { this.nodeCode = nodeCode; }
    public String getSensorClassType() { return sensorClassType; }
    public void setSensorClassType(String sensorClassType) { this.sensorClassType = sensorClassType; }
    public String getUnit() { return unit; }
    public void setUnit(String unit) { this.unit = unit; }
    public String getChannel() { return channel; }
    public void setChannel(String channel) { this.channel = channel; }
    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
    public Integer getIsDeleted() { return isDeleted; }
    public void setIsDeleted(Integer isDeleted) { this.isDeleted = isDeleted; }
}
