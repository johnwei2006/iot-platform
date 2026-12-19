package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 装备实例：由装备类型创建，归属机构。 */
@TableName("iot_equipment")
public class Equipment {

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    private String orgCode;
    private String classCode;
    private String code;
    private String name;
    private String uiPageName;
    /** 地图选点写入的经纬度与安装地址 */
    private String longitude;
    private String latitude;
    private String address;
    private Date createTime;
    private String updateBy;
    private Date updateTime;
    /** 非持久化：列表展示用，传感器/控制设备成员数量 */
    @TableField(exist = false)
    private int sensorCount;
    @TableField(exist = false)
    private int deviceCount;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getOrgCode() { return orgCode; }
    public void setOrgCode(String orgCode) { this.orgCode = orgCode; }
    public String getClassCode() { return classCode; }
    public void setClassCode(String classCode) { this.classCode = classCode; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getUiPageName() { return uiPageName; }
    public void setUiPageName(String uiPageName) { this.uiPageName = uiPageName; }
    public String getLongitude() { return longitude; }
    public void setLongitude(String longitude) { this.longitude = longitude; }
    public String getLatitude() { return latitude; }
    public void setLatitude(String latitude) { this.latitude = latitude; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
    public String getUpdateBy() { return updateBy; }
    public void setUpdateBy(String updateBy) { this.updateBy = updateBy; }
    public Date getUpdateTime() { return updateTime; }
    public void setUpdateTime(Date updateTime) { this.updateTime = updateTime; }
    public int getSensorCount() { return sensorCount; }
    public void setSensorCount(int sensorCount) { this.sensorCount = sensorCount; }
    public int getDeviceCount() { return deviceCount; }
    public void setDeviceCount(int deviceCount) { this.deviceCount = deviceCount; }
}
