package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/** 装备部件类型定义的传感器规格。 */
@TableName("iot_equipment_part_class_sensor")
public class EquipmentPartClassSensor {

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    private String partClassCode;
    private Integer seq;
    private String sensorClassType;
    private String sensorDefaultName;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPartClassCode() { return partClassCode; }
    public void setPartClassCode(String partClassCode) { this.partClassCode = partClassCode; }
    public Integer getSeq() { return seq; }
    public void setSeq(Integer seq) { this.seq = seq; }
    public String getSensorClassType() { return sensorClassType; }
    public void setSensorClassType(String sensorClassType) { this.sensorClassType = sensorClassType; }
    public String getSensorDefaultName() { return sensorDefaultName; }
    public void setSensorDefaultName(String sensorDefaultName) { this.sensorDefaultName = sensorDefaultName; }
}
