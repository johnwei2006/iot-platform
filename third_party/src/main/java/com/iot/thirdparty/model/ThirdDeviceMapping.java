package com.iot.thirdparty.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 设备级映射（iot_third_device_mapping）：一台厂商设备 → 采集节点 + 控制节点。 */
@TableName("iot_third_device_mapping")
public class ThirdDeviceMapping {

    public static final int STATUS_ENABLED = 0;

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
