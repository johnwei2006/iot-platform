package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 装备部件类型字典（全局）：装备类型下的部件，规格挂部件类型。 */
@TableName("iot_equipment_part_class")
public class EquipmentPartClass {

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    /** 所属装备类型编码 */
    private String equipmentClassCode;
    private Integer seq;
    /** 2-8 位全局唯一编码 */
    private String partClassCode;
    private String partDefaultName;
    private String createBy;
    private Date createTime;
    /** 非持久化：列表展示用，部件类型下传感器/控制设备规格数量 */
    @TableField(exist = false)
    private int sensorCount;
    @TableField(exist = false)
    private int deviceCount;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getEquipmentClassCode() { return equipmentClassCode; }
    public void setEquipmentClassCode(String equipmentClassCode) { this.equipmentClassCode = equipmentClassCode; }
    public Integer getSeq() { return seq; }
    public void setSeq(Integer seq) { this.seq = seq; }
    public String getPartClassCode() { return partClassCode; }
    public void setPartClassCode(String partClassCode) { this.partClassCode = partClassCode; }
    public String getPartDefaultName() { return partDefaultName; }
    public void setPartDefaultName(String partDefaultName) { this.partDefaultName = partDefaultName; }
    public String getCreateBy() { return createBy; }
    public void setCreateBy(String createBy) { this.createBy = createBy; }
    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
    public int getSensorCount() { return sensorCount; }
    public void setSensorCount(int sensorCount) { this.sensorCount = sensorCount; }
    public int getDeviceCount() { return deviceCount; }
    public void setDeviceCount(int deviceCount) { this.deviceCount = deviceCount; }
}
