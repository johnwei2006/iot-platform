package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 升级记录（sys_upgrade_record）。 */
@TableName("sys_upgrade_record")
public class UpgradeRecord {

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    @TableField("org_code")
    private String orgCode;
    @TableField("gateway_code")
    private String gatewayCode;
    @TableField("gateway_name")
    private String gatewayName;
    @TableField("firmware_id")
    private String firmwareId;
    @TableField("upgrade_id")
    private String upgradeId;
    @TableField("firmware_type")
    private Integer firmwareType;
    @TableField("app_type")
    private Integer appType;
    @TableField("upgrade_type")
    private Integer upgradeType;
    @TableField("source_version")
    private String sourceVersion;
    @TableField("target_version")
    private String targetVersion;
    @TableField("transfer_protocol")
    private String transferProtocol;
    private String url;
    private String md5;
    @TableField("file_size")
    private Long fileSize;
    private Integer status;
    @TableField("status_text")
    private String statusText;
    private Integer percent;
    @TableField("event_id")
    private Integer eventId;
    @TableField("request_id")
    private String requestId;
    @TableField("command_log_id")
    private String commandLogId;
    @TableField("started_at")
    private Date startedAt;
    @TableField("finished_at")
    private Date finishedAt;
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
    public String getGatewayCode() { return gatewayCode; }
    public void setGatewayCode(String gatewayCode) { this.gatewayCode = gatewayCode; }
    public String getGatewayName() { return gatewayName; }
    public void setGatewayName(String gatewayName) { this.gatewayName = gatewayName; }
    public String getFirmwareId() { return firmwareId; }
    public void setFirmwareId(String firmwareId) { this.firmwareId = firmwareId; }
    public String getUpgradeId() { return upgradeId; }
    public void setUpgradeId(String upgradeId) { this.upgradeId = upgradeId; }
    public Integer getFirmwareType() { return firmwareType; }
    public void setFirmwareType(Integer firmwareType) { this.firmwareType = firmwareType; }
    public Integer getAppType() { return appType; }
    public void setAppType(Integer appType) { this.appType = appType; }
    public Integer getUpgradeType() { return upgradeType; }
    public void setUpgradeType(Integer upgradeType) { this.upgradeType = upgradeType; }
    public String getSourceVersion() { return sourceVersion; }
    public void setSourceVersion(String sourceVersion) { this.sourceVersion = sourceVersion; }
    public String getTargetVersion() { return targetVersion; }
    public void setTargetVersion(String targetVersion) { this.targetVersion = targetVersion; }
    public String getTransferProtocol() { return transferProtocol; }
    public void setTransferProtocol(String transferProtocol) { this.transferProtocol = transferProtocol; }
    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public String getMd5() { return md5; }
    public void setMd5(String md5) { this.md5 = md5; }
    public Long getFileSize() { return fileSize; }
    public void setFileSize(Long fileSize) { this.fileSize = fileSize; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
    public String getStatusText() { return statusText; }
    public void setStatusText(String statusText) { this.statusText = statusText; }
    public Integer getPercent() { return percent; }
    public void setPercent(Integer percent) { this.percent = percent; }
    public Integer getEventId() { return eventId; }
    public void setEventId(Integer eventId) { this.eventId = eventId; }
    public String getRequestId() { return requestId; }
    public void setRequestId(String requestId) { this.requestId = requestId; }
    public String getCommandLogId() { return commandLogId; }
    public void setCommandLogId(String commandLogId) { this.commandLogId = commandLogId; }
    public Date getStartedAt() { return startedAt; }
    public void setStartedAt(Date startedAt) { this.startedAt = startedAt; }
    public Date getFinishedAt() { return finishedAt; }
    public void setFinishedAt(Date finishedAt) { this.finishedAt = finishedAt; }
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
