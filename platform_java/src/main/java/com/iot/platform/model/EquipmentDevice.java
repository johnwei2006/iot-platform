package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/** 装备中的控制设备成员，编码复制自 iot_device_ctrl.device_code。 */
@TableName("iot_equipment_device")
public class EquipmentDevice {

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    private String equipmentId;
    private Integer seq;
    private String deviceId;
    private String deviceCode;
    private String name;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getEquipmentId() { return equipmentId; }
    public void setEquipmentId(String equipmentId) { this.equipmentId = equipmentId; }
    public Integer getSeq() { return seq; }
    public void setSeq(Integer seq) { this.seq = seq; }
    public String getDeviceId() { return deviceId; }
    public void setDeviceId(String deviceId) { this.deviceId = deviceId; }
    public String getDeviceCode() { return deviceCode; }
    public void setDeviceCode(String deviceCode) { this.deviceCode = deviceCode; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
}
