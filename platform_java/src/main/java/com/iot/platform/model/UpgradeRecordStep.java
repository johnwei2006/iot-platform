package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 升级步骤（sys_upgrade_record_step）。 */
@TableName("sys_upgrade_record_step")
public class UpgradeRecordStep {

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    @TableField("record_id")
    private String recordId;
    @TableField("upgrade_id")
    private String upgradeId;
    @TableField("gateway_code")
    private String gatewayCode;
    private Integer seq;
    private Integer status;
    @TableField("status_text")
    private String statusText;
    private Integer percent;
    @TableField("node_id")
    private String nodeId;
    @TableField("event_id")
    private Integer eventId;
    @TableField("reported_at")
    private Date reportedAt;
    @TableField("create_time")
    private Date createTime;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getRecordId() { return recordId; }
    public void setRecordId(String recordId) { this.recordId = recordId; }
    public String getUpgradeId() { return upgradeId; }
    public void setUpgradeId(String upgradeId) { this.upgradeId = upgradeId; }
    public String getGatewayCode() { return gatewayCode; }
    public void setGatewayCode(String gatewayCode) { this.gatewayCode = gatewayCode; }
    public Integer getSeq() { return seq; }
    public void setSeq(Integer seq) { this.seq = seq; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
    public String getStatusText() { return statusText; }
    public void setStatusText(String statusText) { this.statusText = statusText; }
    public Integer getPercent() { return percent; }
    public void setPercent(Integer percent) { this.percent = percent; }
    public String getNodeId() { return nodeId; }
    public void setNodeId(String nodeId) { this.nodeId = nodeId; }
    public Integer getEventId() { return eventId; }
    public void setEventId(Integer eventId) { this.eventId = eventId; }
    public Date getReportedAt() { return reportedAt; }
    public void setReportedAt(Date reportedAt) { this.reportedAt = reportedAt; }
    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
}
