package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/** 装备中的部件实例：按部件类型创建，成员挂部件实例。 */
@TableName("iot_equipment_part")
public class EquipmentPart {

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    private String partClassCode;
    /** 装备类型编码（冗余，便于回查） */
    private String equipmentClassCode;
    private String equipmentId;
    private Integer seq;
    /** 部件名称，支持修改 */
    private String partName;
    /** 非持久化：详情展示用，部件下成员数量 */
    @TableField(exist = false)
    private int sensorCount;
    @TableField(exist = false)
    private int deviceCount;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getPartClassCode() { return partClassCode; }
    public void setPartClassCode(String partClassCode) { this.partClassCode = partClassCode; }
    public String getEquipmentClassCode() { return equipmentClassCode; }
    public void setEquipmentClassCode(String equipmentClassCode) { this.equipmentClassCode = equipmentClassCode; }
    public String getEquipmentId() { return equipmentId; }
    public void setEquipmentId(String equipmentId) { this.equipmentId = equipmentId; }
    public Integer getSeq() { return seq; }
    public void setSeq(Integer seq) { this.seq = seq; }
    public String getPartName() { return partName; }
    public void setPartName(String partName) { this.partName = partName; }
    public int getSensorCount() { return sensorCount; }
    public void setSensorCount(int sensorCount) { this.sensorCount = sensorCount; }
    public int getDeviceCount() { return deviceCount; }
    public void setDeviceCount(int deviceCount) { this.deviceCount = deviceCount; }
}
