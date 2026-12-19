package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/**
 * 第三方设备与平台节点对照（iot_third_device_mapping，设备级）。
 * 一台厂商设备对应两个 iot_node：采集节点（挂全部传感器）+ 控制节点（挂全部控制设备）。
 */
@TableName("iot_third_device_mapping")
public class ThirdDeviceMapping {

    public static final String CATEGORY_VALVE = "VALVE";
    public static final String CATEGORY_FERTIGATOR = "FERTIGATOR";
    public static final String CATEGORY_HEAD = "HEAD";
    public static final String CATEGORY_WEATHER = "WEATHER";
    public static final String CATEGORY_INSECT = "INSECT";
    public static final String CATEGORY_SPOR = "SPOR";
    public static final String CATEGORY_HUIER_VALVE = "HUIER_VALVE";
    public static final String CATEGORY_HUIER_FERT = "HUIER_FERT";

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    @TableField("vendor_code")
    private String vendorCode;
    @TableField("gateway_code")
    private String gatewayCode;
    @TableField("external_device_id")
    private String externalDeviceId;
    @TableField("device_category")
    private String deviceCategory;
    @TableField("collect_node_code")
    private String collectNodeCode;
    @TableField("control_node_code")
    private String controlNodeCode;
    @TableField("extra_params")
    private String extraParams;
    private Integer status;
    private String remark;
    @TableField("create_time")
    private Date createTime;
    @TableField("update_time")
    private Date updateTime;
    @TableField("is_deleted")
    private Integer isDeleted;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getVendorCode() { return vendorCode; }
    public void setVendorCode(String vendorCode) { this.vendorCode = vendorCode; }
    public String getGatewayCode() { return gatewayCode; }
    public void setGatewayCode(String gatewayCode) { this.gatewayCode = gatewayCode; }
    public String getExternalDeviceId() { return externalDeviceId; }
    public void setExternalDeviceId(String externalDeviceId) { this.externalDeviceId = externalDeviceId; }
    public String getDeviceCategory() { return deviceCategory; }
    public void setDeviceCategory(String deviceCategory) { this.deviceCategory = deviceCategory; }
    public String getCollectNodeCode() { return collectNodeCode; }
    public void setCollectNodeCode(String collectNodeCode) { this.collectNodeCode = collectNodeCode; }
    public String getControlNodeCode() { return controlNodeCode; }
    public void setControlNodeCode(String controlNodeCode) { this.controlNodeCode = controlNodeCode; }
    public String getExtraParams() { return extraParams; }
    public void setExtraParams(String extraParams) { this.extraParams = extraParams; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
    public String getRemark() { return remark; }
    public void setRemark(String remark) { this.remark = remark; }
    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
    public Date getUpdateTime() { return updateTime; }
    public void setUpdateTime(Date updateTime) { this.updateTime = updateTime; }
    public Integer getIsDeleted() { return isDeleted; }
    public void setIsDeleted(Integer isDeleted) { this.isDeleted = isDeleted; }
}
