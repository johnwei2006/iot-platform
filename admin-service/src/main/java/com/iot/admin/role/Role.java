package com.iot.admin.role;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.iot.admin.common.JsonTypeHandlers;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * 角色：菜单授权（menuIds），MySQL JSON 列存储。
 * org_code 标识角色归属机构（NULL = 平台级角色，如内置 SUPER_ADMIN）。
 */
@TableName(value = "sys_role", autoResultMap = true)
public class Role {

    @TableId(value = "id", type = IdType.NONE)
    private String id;

    /** 角色编码（大写，如 SUPER_ADMIN；机构管理员角色为 ORG_ADMIN_<机构编码>） */
    private String code;

    /** 归属机构编码；NULL 表示平台级角色 */
    @TableField("org_code")
    private String orgCode;

    private String name;

    /** 授权菜单（含 DIR/MENU/BUTTON 节点 id） */
    @TableField(value = "menu_ids", typeHandler = JsonTypeHandlers.ListStringTypeHandler.class)
    private List<String> menuIds = new ArrayList<String>();

    /** 内置角色不可删除（仅 SUPER_ADMIN） */
    @TableField("built_in")
    private boolean builtIn = false;

    private String status = "ENABLED";

    @TableField("created_at")
    private Date createdAt = new Date();

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getOrgCode() { return orgCode; }
    public void setOrgCode(String orgCode) { this.orgCode = orgCode; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public List<String> getMenuIds() { return menuIds; }
    public void setMenuIds(List<String> menuIds) { this.menuIds = menuIds == null ? new ArrayList<String>() : menuIds; }
    public boolean isBuiltIn() { return builtIn; }
    public void setBuiltIn(boolean builtIn) { this.builtIn = builtIn; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }
}
