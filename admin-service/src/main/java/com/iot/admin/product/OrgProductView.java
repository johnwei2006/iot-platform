package com.iot.admin.product;

import java.util.Date;

/** 机构产品列表行：机构 + 产品 + SSO 导航配置，inherited 表示从上级机构继承。 */
public class OrgProductView {

    private String id;
    private String orgId;
    private String orgCode;
    private String orgName;
    private String productId;
    private String productCode;
    private String productName;
    private String ssoNavName;
    private Date validFrom;
    private Date validTo;
    private String ssoNavUrl;
    private String status;
    private boolean inherited;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getOrgId() { return orgId; }
    public void setOrgId(String orgId) { this.orgId = orgId; }
    public String getOrgCode() { return orgCode; }
    public void setOrgCode(String orgCode) { this.orgCode = orgCode; }
    public String getOrgName() { return orgName; }
    public void setOrgName(String orgName) { this.orgName = orgName; }
    public String getProductId() { return productId; }
    public void setProductId(String productId) { this.productId = productId; }
    public String getProductCode() { return productCode; }
    public void setProductCode(String productCode) { this.productCode = productCode; }
    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }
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
    public boolean isInherited() { return inherited; }
    public void setInherited(boolean inherited) { this.inherited = inherited; }
}
