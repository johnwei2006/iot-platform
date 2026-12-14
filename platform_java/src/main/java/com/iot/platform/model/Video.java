package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/**
 * 视频设备：来自萤石/乐橙等云平台的摄像头。
 *
 * <p>area_id 关联 iot_area.id（varchar(36) UUID），与网关/节点/传感器/控制设备一致；
 * channel 存字符串而非数字，厂商通道号可能是 "1" / "01" 这类带前导零的值。</p>
 */
@TableName("iot_video")
public class Video {

    @TableId(value = "id", type = IdType.INPUT)
    private String id;
    /** 归属机构 */
    private String orgCode;
    /** 关联区域ID（iot_area.id） */
    private String areaId;
    /** 厂商侧摄像头ID */
    private String cameraId;
    /** 设备名称 */
    private String cameraName;
    /** 来源编码 */
    private String sourceCode;
    /** 厂商：1=萤石(海康系) 2=乐橙(大华系) */
    private Integer firm;
    /** 设备序列号 */
    @TableField("deviceserial")
    private String deviceSerial;
    /** 通道号 */
    private String channel;
    /** 是否为摄像头任务设备 */
    @TableField("iscameratask")
    private Integer isCameraTask;
    /** 缩略图URL */
    @TableField("imageurl")
    private String imageurl;
    /** 是否隐藏 */
    @TableField("ishide")
    private Integer isHide;
    /** 经度 */
    private String longitude;
    /** 纬度 */
    private String latitude;
    /** 厂商appKey（留档） */
    @TableField("appkey")
    private String appkey;
    /** 排序 */
    private Integer sort;
    private String createBy;
    private java.util.Date createTime;
    private String updateBy;
    private java.util.Date updateTime;
    private Integer isDeleted;
    /** 属主（SELF 数据权限） */
    private String ownerUserId;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getOrgCode() { return orgCode; }
    public void setOrgCode(String orgCode) { this.orgCode = orgCode; }
    public String getAreaId() { return areaId; }
    public void setAreaId(String areaId) { this.areaId = areaId; }
    public String getCameraId() { return cameraId; }
    public void setCameraId(String cameraId) { this.cameraId = cameraId; }
    public String getCameraName() { return cameraName; }
    public void setCameraName(String cameraName) { this.cameraName = cameraName; }
    public String getSourceCode() { return sourceCode; }
    public void setSourceCode(String sourceCode) { this.sourceCode = sourceCode; }
    public Integer getFirm() { return firm; }
    public void setFirm(Integer firm) { this.firm = firm; }
    public String getDeviceSerial() { return deviceSerial; }
    public void setDeviceSerial(String deviceSerial) { this.deviceSerial = deviceSerial; }
    public String getChannel() { return channel; }
    public void setChannel(String channel) { this.channel = channel; }
    public Integer getIsCameraTask() { return isCameraTask; }
    public void setIsCameraTask(Integer isCameraTask) { this.isCameraTask = isCameraTask; }
    public String getImageurl() { return imageurl; }
    public void setImageurl(String imageurl) { this.imageurl = imageurl; }
    public Integer getIsHide() { return isHide; }
    public void setIsHide(Integer isHide) { this.isHide = isHide; }
    public String getLongitude() { return longitude; }
    public void setLongitude(String longitude) { this.longitude = longitude; }
    public String getLatitude() { return latitude; }
    public void setLatitude(String latitude) { this.latitude = latitude; }
    public String getAppkey() { return appkey; }
    public void setAppkey(String appkey) { this.appkey = appkey; }
    public Integer getSort() { return sort; }
    public void setSort(Integer sort) { this.sort = sort; }
    public String getCreateBy() { return createBy; }
    public void setCreateBy(String createBy) { this.createBy = createBy; }
    public java.util.Date getCreateTime() { return createTime; }
    public void setCreateTime(java.util.Date createTime) { this.createTime = createTime; }
    public String getUpdateBy() { return updateBy; }
    public void setUpdateBy(String updateBy) { this.updateBy = updateBy; }
    public java.util.Date getUpdateTime() { return updateTime; }
    public void setUpdateTime(java.util.Date updateTime) { this.updateTime = updateTime; }
    public Integer getIsDeleted() { return isDeleted; }
    public void setIsDeleted(Integer isDeleted) { this.isDeleted = isDeleted; }
    public String getOwnerUserId() { return ownerUserId; }
    public void setOwnerUserId(String ownerUserId) { this.ownerUserId = ownerUserId; }
}
