package com.iot.admin.product;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 机构已分配产品，唯一键 product_id + org_id。 */
@TableName("sys_product_org")
public class ProductOrg {

    @TableId(value = "id", type = IdType.NONE)
    private String id;

    @TableField("product_id")
    private String productId;

    @TableField("org_id")
    private String orgId;

    /** 机构编码（创建时随 org_id 带出） */
    @TableField("org_code")
    private String orgCode;

    @TableField("sso_nav_name")
    private String ssoNavName;

    @TableField("valid_from")
    private Date validFrom;

    @TableField("valid_to")
    private Date validTo;

    @TableField("sso_nav_url")
    private String ssoNavUrl;

    private String status = "正式";

    @TableField("created_at")
    private Date createdAt = new Date();

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getProductId() { return productId; }
    public void setProductId(String productId) { this.productId = productId; }
    public String getOrgId() { return orgId; }
    public void setOrgId(String orgId) { this.orgId = orgId; }
    public String getOrgCode() { return orgCode; }
    public void setOrgCode(String orgCode) { this.orgCode = orgCode; }
    public String getSsoNavName() { return ssoNavName; }
    public void setSsoNavName(String ssoNavName) { this.ssoNavName = ssoNavName; }
    public Date getValidFrom() { return validFrom; }
    public void setValidFrom(Date validFrom) { this.validFrom = validFrom; }
    public Date getValidTo() { return validTo; }
    public void setValidTo(Date validTo) { this.validTo = validTo; }
    public String getSsoNavUrl() { return ssoNavUrl; }
    public void setSsoNavUrl(String ssoNavUrl) { this.ssoNavUrl = ssoNavUrl; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }
}
