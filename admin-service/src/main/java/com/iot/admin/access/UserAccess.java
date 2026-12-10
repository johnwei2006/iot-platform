package com.iot.admin.access;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** Web 访问记录（sys_user_access），展示字段由查询时关联用户/机构/菜单补齐。 */
@TableName("sys_user_access")
public class UserAccess {

    @TableId(value = "id", type = IdType.NONE)
    private String id;

    @TableField("org_code")
    private String orgCode;

    @TableField("user_id")
    private String userId;

    @TableField("menu_id")
    private String menuId;

    @TableField("user_ip")
    private String userIp;

    private String address;

    @TableField("updated_time")
    private Date updatedTime;

    @TableField(exist = false)
    private String username;

    @TableField(exist = false)
    private String orgName;

    @TableField(exist = false)
    private String menuName;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getOrgCode() { return orgCode; }
    public void setOrgCode(String orgCode) { this.orgCode = orgCode; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getMenuId() { return menuId; }
    public void setMenuId(String menuId) { this.menuId = menuId; }
    public String getUserIp() { return userIp; }
    public void setUserIp(String userIp) { this.userIp = userIp; }
    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address; }
    public Date getUpdatedTime() { return updatedTime; }
    public void setUpdatedTime(Date updatedTime) { this.updatedTime = updatedTime; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getOrgName() { return orgName; }
    public void setOrgName(String orgName) { this.orgName = orgName; }
    public String getMenuName() { return menuName; }
    public void setMenuName(String menuName) { this.menuName = menuName; }
}
