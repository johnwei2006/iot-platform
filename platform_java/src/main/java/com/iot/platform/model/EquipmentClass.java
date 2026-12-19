package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 装备类型字典（全局，无机构维度）。 */
@TableName("iot_equipment_class")
public class EquipmentClass {

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    /** 6 位全局唯一编码 */
    private String code;
    private String defaultName;
    private String uiPageName;
    /** 地图图标 key：按装备类型区分分布图 marker 图标 */
    private String icon;
    private String createBy;
    private Date createTime;
    /** 非持久化：列表展示用，传感器/控制设备规格数量 */
    @TableField(exist = false)
    private int sensorCount;
    @TableField(exist = false)
    private int deviceCount;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getDefaultName() { return defaultName; }
    public void setDefaultName(String defaultName) { this.defaultName = defaultName; }
    public String getUiPageName() { return uiPageName; }
    public void setUiPageName(String uiPageName) { this.uiPageName = uiPageName; }
    public String getIcon() { return icon; }
    public void setIcon(String icon) { this.icon = icon; }
    public String getCreateBy() { return createBy; }
    public void setCreateBy(String createBy) { this.createBy = createBy; }
    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
    public int getSensorCount() { return sensorCount; }
    public void setSensorCount(int sensorCount) { this.sensorCount = sensorCount; }
    public int getDeviceCount() { return deviceCount; }
    public void setDeviceCount(int deviceCount) { this.deviceCount = deviceCount; }
}
