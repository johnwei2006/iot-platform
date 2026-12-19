package com.iot.thirdparty.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.util.Date;

/** 指标映射（iot_third_metric_mapping）：厂商字段 → 平台传感器/通道/类型/数值变换。 */
@TableName("iot_third_metric_mapping")
public class ThirdMetricMapping {

    public static final String KIND_SENSOR = "SENSOR";
    public static final String KIND_STATUS = "STATUS";
    public static final int STATUS_ENABLED = 0;

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    @TableField("vendor_code")
    private String vendorCode;
    @TableField("external_device_id")
    private String externalDeviceId;
    @TableField("external_metric")
    private String externalMetric;
    @TableField("data_kind")
    private String dataKind;
    @TableField("sensor_code")
    private String sensorCode;
    private Integer channel;
    @TableField("sensor_class_type")
    private String sensorClassType;
    private String unit;
    private BigDecimal scale;
    @TableField("offset_value")
    private BigDecimal offsetValue;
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
    public String getExternalDeviceId() { return externalDeviceId; }
    public void setExternalDeviceId(String externalDeviceId) { this.externalDeviceId = externalDeviceId; }
    public String getExternalMetric() { return externalMetric; }
    public void setExternalMetric(String externalMetric) { this.externalMetric = externalMetric; }
    public String getDataKind() { return dataKind; }
    public void setDataKind(String dataKind) { this.dataKind = dataKind; }
    public String getSensorCode() { return sensorCode; }
    public void setSensorCode(String sensorCode) { this.sensorCode = sensorCode; }
    public Integer getChannel() { return channel; }
    public void setChannel(Integer channel) { this.channel = channel; }
    public String getSensorClassType() { return sensorClassType; }
    public void setSensorClassType(String sensorClassType) { this.sensorClassType = sensorClassType; }
    public String getUnit() { return unit; }
    public void setUnit(String unit) { this.unit = unit; }
    public BigDecimal getScale() { return scale; }
    public void setScale(BigDecimal scale) { this.scale = scale; }
    public BigDecimal getOffsetValue() { return offsetValue; }
    public void setOffsetValue(BigDecimal offsetValue) { this.offsetValue = offsetValue; }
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
