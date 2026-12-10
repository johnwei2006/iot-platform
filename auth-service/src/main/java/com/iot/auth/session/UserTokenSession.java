package com.iot.auth.session;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/** 有效 JWT 会话：一行一个 access token（jti）。 */
@TableName("sys_user_token_session")
public class UserTokenSession {

    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_REVOKED = "REVOKED";
    public static final String STATUS_EXPIRED = "EXPIRED";

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    @TableField("user_id")
    private String userId;
    private String username;
    @TableField("org_code")
    private String orgCode;
    @TableField("client_id")
    private String clientId;
    @TableField("device_id")
    private String deviceId;
    @TableField("token_version")
    private long tokenVersion;
    @TableField("user_ip")
    private String userIp;
    @TableField("issued_at")
    private Date issuedAt;
    @TableField("expires_at")
    private Date expiresAt;
    @TableField("last_seen_at")
    private Date lastSeenAt;
    private String status = STATUS_ACTIVE;
    @TableField("revoke_reason")
    private String revokeReason;
    @TableField("revoke_at")
    private Date revokeAt;
    @TableField("created_at")
    private Date createdAt = new Date();
    @TableField("updated_at")
    private Date updatedAt = new Date();

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getOrgCode() { return orgCode; }
    public void setOrgCode(String orgCode) { this.orgCode = orgCode; }
    public String getClientId() { return clientId; }
    public void setClientId(String clientId) { this.clientId = clientId; }
    public String getDeviceId() { return deviceId; }
    public void setDeviceId(String deviceId) { this.deviceId = deviceId; }
    public long getTokenVersion() { return tokenVersion; }
    public void setTokenVersion(long tokenVersion) { this.tokenVersion = tokenVersion; }
    public String getUserIp() { return userIp; }
    public void setUserIp(String userIp) { this.userIp = userIp; }
    public Date getIssuedAt() { return issuedAt; }
    public void setIssuedAt(Date issuedAt) { this.issuedAt = issuedAt; }
    public Date getExpiresAt() { return expiresAt; }
    public void setExpiresAt(Date expiresAt) { this.expiresAt = expiresAt; }
    public Date getLastSeenAt() { return lastSeenAt; }
    public void setLastSeenAt(Date lastSeenAt) { this.lastSeenAt = lastSeenAt; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getRevokeReason() { return revokeReason; }
    public void setRevokeReason(String revokeReason) { this.revokeReason = revokeReason; }
    public Date getRevokeAt() { return revokeAt; }
    public void setRevokeAt(Date revokeAt) { this.revokeAt = revokeAt; }
    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }
    public Date getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Date updatedAt) { this.updatedAt = updatedAt; }
}
