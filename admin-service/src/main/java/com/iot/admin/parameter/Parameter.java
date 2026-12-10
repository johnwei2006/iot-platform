package com.iot.admin.parameter;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

/** 参数模板：定义可被机构个性化的配置项。 */
@TableName("sys_parameter")
public class Parameter {

    @TableId(value = "id", type = IdType.NONE)
    private String id;

    /** 产品模块编码（sys_product.code） */
    private String module;

    private String code;
    private String name;

    /** 0-布尔 1-数字 2-字符串 3-下拉 4-图片 5-地图缩放 */
    private Integer type;

    @TableField("default_value")
    private String defaultValue;

    /** 1-系统级(机构锁定) 0-可配置 2-不展示 */
    @TableField("is_system")
    private Integer isSystem;

    /** 展示用产品名，不落库 */
    @TableField(exist = false)
    private String moduleName;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getModule() { return module; }
    public void setModule(String module) { this.module = module; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Integer getType() { return type; }
    public void setType(Integer type) { this.type = type; }
    public String getDefaultValue() { return defaultValue; }
    public void setDefaultValue(String defaultValue) { this.defaultValue = defaultValue; }
    public Integer getIsSystem() { return isSystem; }
    public void setIsSystem(Integer isSystem) { this.isSystem = isSystem; }
    public String getModuleName() { return moduleName; }
    public void setModuleName(String moduleName) { this.moduleName = moduleName; }
}
