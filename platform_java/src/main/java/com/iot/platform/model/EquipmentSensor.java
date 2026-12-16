package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/** 装备中的传感器成员，编码复制自 iot_sensor.sensor_code。 */
@TableName("iot_equipment_sensor")
public class EquipmentSensor {

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    private String equipmentId;
    private Integer seq;
    private String sensorId;
    private String sensorCode;
    private String name;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getEquipmentId() { return equipmentId; }
    public void setEquipmentId(String equipmentId) { this.equipmentId = equipmentId; }
    public Integer getSeq() { return seq; }
    public void setSeq(Integer seq) { this.seq = seq; }
    public String getSensorId() { return sensorId; }
    public void setSensorId(String sensorId) { this.sensorId = sensorId; }
    public String getSensorCode() { return sensorCode; }
    public void setSensorCode(String sensorCode) { this.sensorCode = sensorCode; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
}
