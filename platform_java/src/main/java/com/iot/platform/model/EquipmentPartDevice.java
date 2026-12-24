package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/** 装备部件中的控制设备成员，编码复制自 iot_device_ctrl.device_code。 */
@TableName("iot_equipment_part_device")
public class EquipmentPartDevice {

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    /** 部件实例 ID */
    private String partId;
    /** 部件类型编码（冗余，便于回查） */
    private String partClassCode;
    private Integer seq;
    private String deviceId;
    private String deviceCode;
    private String deviceName;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPartId() { return partId; }
    public void setPartId(String partId) { this.partId = partId; }
    public String getPartClassCode() { return partClassCode; }
    public void setPartClassCode(String partClassCode) { this.partClassCode = partClassCode; }
    public Integer getSeq() { return seq; }
    public void setSeq(Integer seq) { this.seq = seq; }
    public String getDeviceId() { return deviceId; }
    public void setDeviceId(String deviceId) { this.deviceId = deviceId; }
    public String getDeviceCode() { return deviceCode; }
    public void setDeviceCode(String deviceCode) { this.deviceCode = deviceCode; }
    public String getDeviceName() { return deviceName; }
    public void setDeviceName(String deviceName) { this.deviceName = deviceName; }
}
