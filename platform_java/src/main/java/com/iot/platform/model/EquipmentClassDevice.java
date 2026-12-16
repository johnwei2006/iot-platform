package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/** 装备类型定义的控制设备成员规格。 */
@TableName("iot_equipment_class_device")
public class EquipmentClassDevice {

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    private String classCode;
    private Integer seq;
    private String deviceClassType;
    private String defaultName;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getClassCode() { return classCode; }
    public void setClassCode(String classCode) { this.classCode = classCode; }
    public Integer getSeq() { return seq; }
    public void setSeq(Integer seq) { this.seq = seq; }
    public String getDeviceClassType() { return deviceClassType; }
    public void setDeviceClassType(String deviceClassType) { this.deviceClassType = deviceClassType; }
    public String getDefaultName() { return defaultName; }
    public void setDefaultName(String defaultName) { this.defaultName = defaultName; }
}
