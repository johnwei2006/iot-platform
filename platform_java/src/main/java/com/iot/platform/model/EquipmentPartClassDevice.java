package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/** 装备部件类型定义的控制设备规格。 */
@TableName("iot_equipment_part_class_device")
public class EquipmentPartClassDevice {

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    private String partClassCode;
    private Integer seq;
    private String deviceClassType;
    private String deviceDefaultName;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPartClassCode() { return partClassCode; }
    public void setPartClassCode(String partClassCode) { this.partClassCode = partClassCode; }
    public Integer getSeq() { return seq; }
    public void setSeq(Integer seq) { this.seq = seq; }
    public String getDeviceClassType() { return deviceClassType; }
    public void setDeviceClassType(String deviceClassType) { this.deviceClassType = deviceClassType; }
    public String getDeviceDefaultName() { return deviceDefaultName; }
    public void setDeviceDefaultName(String deviceDefaultName) { this.deviceDefaultName = deviceDefaultName; }
}
