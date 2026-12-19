package com.iot.thirdparty.model;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 虚拟网关（iot_gateway，仅自动建档所需字段）。 */
@TableName("iot_gateway")
public class VirtualGateway {

    @TableId(value = "id")
    private String id;
    @TableField("gateway_code")
    private String gatewayCode;
    private String name;
    @TableField("gateway_kind")
    private String gatewayKind;
    @TableField("vendor_code")
    private String vendorCode;
    private String status;
    @TableField("created_at")
    private Date createdAt;
    @TableField("updated_at")
    private Date updatedAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getGatewayCode() { return gatewayCode; }
    public void setGatewayCode(String gatewayCode) { this.gatewayCode = gatewayCode; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getGatewayKind() { return gatewayKind; }
    public void setGatewayKind(String gatewayKind) { this.gatewayKind = gatewayKind; }
    public String getVendorCode() { return vendorCode; }
    public void setVendorCode(String vendorCode) { this.vendorCode = vendorCode; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }
    public Date getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Date updatedAt) { this.updatedAt = updatedAt; }
}
