package com.iot.admin.parameter;

/** 机构参数列表行：机构参数副本 + 模板定义 + 机构名称。 */
public class OrgParameterView {

    private String id;
    private String orgId;
    private String orgCode;
    private String orgName;
    private String module;
    private String code;
    private String name;
    private Integer type;
    private String value;
    private Integer isSystem;
    private String moduleName;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getOrgId() { return orgId; }
    public void setOrgId(String orgId) { this.orgId = orgId; }
    public String getOrgCode() { return orgCode; }
    public void setOrgCode(String orgCode) { this.orgCode = orgCode; }
    public String getOrgName() { return orgName; }
    public void setOrgName(String orgName) { this.orgName = orgName; }
    public String getModule() { return module; }
    public void setModule(String module) { this.module = module; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Integer getType() { return type; }
    public void setType(Integer type) { this.type = type; }
    public String getValue() { return value; }
    public void setValue(String value) { this.value = value; }
    public Integer getIsSystem() { return isSystem; }
    public void setIsSystem(Integer isSystem) { this.isSystem = isSystem; }
    public String getModuleName() { return moduleName; }
    public void setModuleName(String moduleName) { this.moduleName = moduleName; }
    public boolean isLocked() { return Integer.valueOf(1).equals(isSystem); }
}
