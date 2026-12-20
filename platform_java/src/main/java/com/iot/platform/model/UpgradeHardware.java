package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 固件定义（sys_upgrade_hardware）。 */
@TableName("sys_upgrade_hardware")
public class UpgradeHardware {

    public static final String ENABLED = "ENABLED";
    public static final String DISABLED = "DISABLED";

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    @TableField("org_code")
    private String orgCode;
    @TableField("firmware_type")
    private Integer firmwareType;
    @TableField("app_type")
    private Integer appType;
    @TableField("transfer_protocol")
    private String transferProtocol;
    private String version;
    private Integer differential;
    @TableField("base_version")
    private String baseVersion;
    private String description;
    @TableField("file_path")
    private String filePath;
    @TableField("file_url")
    private String fileUrl;
    private String md5;
    @TableField("file_size")
    private Long fileSize;
    private String status;
    @TableField("create_by")
    private String createBy;
    @TableField("create_time")
    private Date createTime;
    @TableField("update_by")
    private String updateBy;
    @TableField("update_time")
    private Date updateTime;
    @TableField("is_deleted")
    private Integer isDeleted;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getOrgCode() { return orgCode; }
    public void setOrgCode(String orgCode) { this.orgCode = orgCode; }
    public Integer getFirmwareType() { return firmwareType; }
    public void setFirmwareType(Integer firmwareType) { this.firmwareType = firmwareType; }
    public Integer getAppType() { return appType; }
    public void setAppType(Integer appType) { this.appType = appType; }
    public String getTransferProtocol() { return transferProtocol; }
    public void setTransferProtocol(String transferProtocol) { this.transferProtocol = transferProtocol; }
    public String getVersion() { return version; }
    public void setVersion(String version) { this.version = version; }
    public Integer getDifferential() { return differential; }
    public void setDifferential(Integer differential) { this.differential = differential; }
    public String getBaseVersion() { return baseVersion; }
    public void setBaseVersion(String baseVersion) { this.baseVersion = baseVersion; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getFilePath() { return filePath; }
    public void setFilePath(String filePath) { this.filePath = filePath; }
    public String getFileUrl() { return fileUrl; }
    public void setFileUrl(String fileUrl) { this.fileUrl = fileUrl; }
    public String getMd5() { return md5; }
    public void setMd5(String md5) { this.md5 = md5; }
    public Long getFileSize() { return fileSize; }
    public void setFileSize(Long fileSize) { this.fileSize = fileSize; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getCreateBy() { return createBy; }
    public void setCreateBy(String createBy) { this.createBy = createBy; }
    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
    public String getUpdateBy() { return updateBy; }
    public void setUpdateBy(String updateBy) { this.updateBy = updateBy; }
    public Date getUpdateTime() { return updateTime; }
    public void setUpdateTime(Date updateTime) { this.updateTime = updateTime; }
    public Integer getIsDeleted() { return isDeleted; }
    public void setIsDeleted(Integer isDeleted) { this.isDeleted = isDeleted; }
}
