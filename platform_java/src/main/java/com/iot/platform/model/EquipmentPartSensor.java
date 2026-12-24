package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/** 装备部件中的传感器成员，编码复制自 iot_sensor.sensor_code。 */
@TableName("iot_equipment_part_sensor")
public class EquipmentPartSensor {

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    /** 部件实例 ID */
    private String partId;
    /** 部件类型编码（冗余，便于回查） */
    private String partClassCode;
    private Integer seq;
    private String sensorId;
    private String sensorCode;
    private String sensorName;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPartId() { return partId; }
    public void setPartId(String partId) { this.partId = partId; }
    public String getPartClassCode() { return partClassCode; }
    public void setPartClassCode(String partClassCode) { this.partClassCode = partClassCode; }
    public Integer getSeq() { return seq; }
    public void setSeq(Integer seq) { this.seq = seq; }
    public String getSensorId() { return sensorId; }
    public void setSensorId(String sensorId) { this.sensorId = sensorId; }
    public String getSensorCode() { return sensorCode; }
    public void setSensorCode(String sensorCode) { this.sensorCode = sensorCode; }
    public String getSensorName() { return sensorName; }
    public void setSensorName(String sensorName) { this.sensorName = sensorName; }
}
