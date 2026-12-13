package com.iot.admin.parameter;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 机构参数：模板在机构下的副本，系统级参数锁定不可修改。 */
@TableName("sys_parameter_org")
public class OrgParameter {

    @TableId(value = "id", type = IdType.NONE)
    private String id;

    @TableField("org_id")
    private String orgId;

    /** 机构编码（创建时随 org_id 带出） */
    @TableField("org_code")
    private String orgCode;

    @TableField("parameter_code")
    private String parameterCode;

    private String module;
    private String value;

    @TableField("updated_by")
    private String updatedBy;

    @TableField("created_at")
    private Date createdAt;

    @TableField("updated_at")
    private Date updatedAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getOrgId() { return orgId; }
    public void setOrgId(String orgId) { this.orgId = orgId; }
    public String getOrgCode() { return orgCode; }
    public void setOrgCode(String orgCode) { this.orgCode = orgCode; }
    public String getParameterCode() { return parameterCode; }
    public void setParameterCode(String parameterCode) { this.parameterCode = parameterCode; }
    public String getModule() { return module; }
    public void setModule(String module) { this.module = module; }
    public String getValue() { return value; }
    public void setValue(String value) { this.value = value; }
    public String getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }
    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }
    public Date getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Date updatedAt) { this.updatedAt = updatedAt; }
}
