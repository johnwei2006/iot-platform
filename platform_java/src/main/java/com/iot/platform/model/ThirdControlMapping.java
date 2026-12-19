package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 控制动作模板（iot_third_control_mapping）：厂商×设备大类×动作 → HTTP 路径+请求体模板+反馈模式。 */
@TableName("iot_third_control_mapping")
public class ThirdControlMapping {

    public static final String MODE_SYNC = "SYNC_RESULT";
    public static final String MODE_CALLBACK = "VENDOR_CALLBACK";
    public static final String MODE_POLL = "POLL_STATUS";

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    @TableField("vendor_code")
    private String vendorCode;
    @TableField("device_category")
    private String deviceCategory;
    private String action;
    @TableField("http_path")
    private String httpPath;
    @TableField("body_template")
    private String bodyTemplate;
    @TableField("success_condition")
    private String successCondition;
    @TableField("feedback_mode")
    private String feedbackMode;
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
    public String getDeviceCategory() { return deviceCategory; }
    public void setDeviceCategory(String deviceCategory) { this.deviceCategory = deviceCategory; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getHttpPath() { return httpPath; }
    public void setHttpPath(String httpPath) { this.httpPath = httpPath; }
    public String getBodyTemplate() { return bodyTemplate; }
    public void setBodyTemplate(String bodyTemplate) { this.bodyTemplate = bodyTemplate; }
    public String getSuccessCondition() { return successCondition; }
    public void setSuccessCondition(String successCondition) { this.successCondition = successCondition; }
    public String getFeedbackMode() { return feedbackMode; }
    public void setFeedbackMode(String feedbackMode) { this.feedbackMode = feedbackMode; }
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
