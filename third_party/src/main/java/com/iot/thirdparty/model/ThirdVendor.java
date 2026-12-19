package com.iot.thirdparty.model;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;

/** 厂商信息（iot_third_vendor，只读）。status：0-启用 1-停用。 */
@TableName("iot_third_vendor")
public class ThirdVendor {

    public static final int STATUS_ENABLED = 0;

    @TableField("vendor_code")
    private String vendorCode;
    private Integer status;
    @TableField("is_deleted")
    private Integer isDeleted;

    public String getVendorCode() { return vendorCode; }
    public void setVendorCode(String vendorCode) { this.vendorCode = vendorCode; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
    public Integer getIsDeleted() { return isDeleted; }
    public void setIsDeleted(Integer isDeleted) { this.isDeleted = isDeleted; }
}
