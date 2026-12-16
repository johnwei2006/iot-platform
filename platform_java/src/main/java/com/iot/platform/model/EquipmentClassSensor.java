package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/** 装备类型定义的传感器成员规格。 */
@TableName("iot_equipment_class_sensor")
public class EquipmentClassSensor {

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    private String classCode;
    private Integer seq;
    private String sensorClassType;
    private String defaultName;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getClassCode() { return classCode; }
    public void setClassCode(String classCode) { this.classCode = classCode; }
    public Integer getSeq() { return seq; }
    public void setSeq(Integer seq) { this.seq = seq; }
    public String getSensorClassType() { return sensorClassType; }
    public void setSensorClassType(String sensorClassType) { this.sensorClassType = sensorClassType; }
    public String getDefaultName() { return defaultName; }
    public void setDefaultName(String defaultName) { this.defaultName = defaultName; }
}
