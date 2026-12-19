package com.iot.platform.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.util.Date;

/**
 * 第三方厂商接入方式配置（iot_third_endpoint）。
 * channel_type：MQTT / REST；direction：PULL / PUSH / OUT / IN。
 * 密钥字段（mqtt_password_enc / api_key_enc / secret_enc / webhook_token_enc）为 AES-GCM 密文。
 */
@TableName("iot_third_endpoint")
public class ThirdEndpoint {

    public static final String CHANNEL_MQTT = "MQTT";
    public static final String CHANNEL_REST = "REST";

    @TableId(value = "id", type = IdType.NONE)
    private String id;
    @TableField("vendor_code")
    private String vendorCode;
    @TableField("channel_type")
    private String channelType;
    @TableField("direction")
    private String direction;
    private Integer status;
    @TableField("gateway_code")
    private String gatewayCode;
    @TableField("mqtt_broker_url")
    private String mqttBrokerUrl;
    @TableField("mqtt_username")
    private String mqttUsername;
    @TableField("mqtt_password_enc")
    private String mqttPasswordEnc;
    @TableField("mqtt_topics")
    private String mqttTopics;
    @TableField("mqtt_qos")
    private Integer mqttQos;
    @TableField("mqtt_client_id_prefix")
    private String mqttClientIdPrefix;
    @TableField("keepalive_seconds")
    private Integer keepaliveSeconds;
    @TableField("rest_base_url")
    private String restBaseUrl;
    /** 鉴权：NONE/API_KEY/BASIC/BEARER/HMAC/PASSWORD_LOGIN（登录换 token） */
    @TableField("auth_type")
    private String authType;
    @TableField("login_path")
    private String loginPath;
    @TableField("tenant_id")
    private String tenantId;
    @TableField("username_enc")
    private String usernameEnc;
    @TableField("password_enc")
    private String passwordEnc;
    @TableField("extra_params")
    private String extraParams;
    @TableField("api_key_enc")
    private String apiKeyEnc;
    @TableField("secret_enc")
    private String secretEnc;
    @TableField("rest_timeout_ms")
    private Integer restTimeoutMs;
    @TableField("poll_interval_seconds")
    private Integer pollIntervalSeconds;
    @TableField("webhook_token_enc")
    private String webhookTokenEnc;
    @TableField("webhook_callback_path")
    private String webhookCallbackPath;
    @TableField("create_time")
    private Date createTime;
    @TableField("update_time")
    private Date updateTime;
    @TableField("is_deleted")
    private Integer isDeleted;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getVendorCode() { return vendorCode; }
    public void setVendorCode(String vendorCode) { this.vendorCode = vendorCode; }
    public String getChannelType() { return channelType; }
    public void setChannelType(String channelType) { this.channelType = channelType; }
    public String getDirection() { return direction; }
    public void setDirection(String direction) { this.direction = direction; }
    public Integer getStatus() { return status; }
    public void setStatus(Integer status) { this.status = status; }
    public String getGatewayCode() { return gatewayCode; }
    public void setGatewayCode(String gatewayCode) { this.gatewayCode = gatewayCode; }
    public String getMqttBrokerUrl() { return mqttBrokerUrl; }
    public void setMqttBrokerUrl(String mqttBrokerUrl) { this.mqttBrokerUrl = mqttBrokerUrl; }
    public String getMqttUsername() { return mqttUsername; }
    public void setMqttUsername(String mqttUsername) { this.mqttUsername = mqttUsername; }
    public String getMqttPasswordEnc() { return mqttPasswordEnc; }
    public void setMqttPasswordEnc(String mqttPasswordEnc) { this.mqttPasswordEnc = mqttPasswordEnc; }
    public String getMqttTopics() { return mqttTopics; }
    public void setMqttTopics(String mqttTopics) { this.mqttTopics = mqttTopics; }
    public Integer getMqttQos() { return mqttQos; }
    public void setMqttQos(Integer mqttQos) { this.mqttQos = mqttQos; }
    public String getMqttClientIdPrefix() { return mqttClientIdPrefix; }
    public void setMqttClientIdPrefix(String mqttClientIdPrefix) { this.mqttClientIdPrefix = mqttClientIdPrefix; }
    public Integer getKeepaliveSeconds() { return keepaliveSeconds; }
    public void setKeepaliveSeconds(Integer keepaliveSeconds) { this.keepaliveSeconds = keepaliveSeconds; }
    public String getRestBaseUrl() { return restBaseUrl; }
    public void setRestBaseUrl(String restBaseUrl) { this.restBaseUrl = restBaseUrl; }
    public String getAuthType() { return authType; }
    public void setAuthType(String authType) { this.authType = authType; }
    public String getLoginPath() { return loginPath; }
    public void setLoginPath(String loginPath) { this.loginPath = loginPath; }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getUsernameEnc() { return usernameEnc; }
    public void setUsernameEnc(String usernameEnc) { this.usernameEnc = usernameEnc; }
    public String getPasswordEnc() { return passwordEnc; }
    public void setPasswordEnc(String passwordEnc) { this.passwordEnc = passwordEnc; }
    public String getExtraParams() { return extraParams; }
    public void setExtraParams(String extraParams) { this.extraParams = extraParams; }
    public String getApiKeyEnc() { return apiKeyEnc; }
    public void setApiKeyEnc(String apiKeyEnc) { this.apiKeyEnc = apiKeyEnc; }
    public String getSecretEnc() { return secretEnc; }
    public void setSecretEnc(String secretEnc) { this.secretEnc = secretEnc; }
    public Integer getRestTimeoutMs() { return restTimeoutMs; }
    public void setRestTimeoutMs(Integer restTimeoutMs) { this.restTimeoutMs = restTimeoutMs; }
    public Integer getPollIntervalSeconds() { return pollIntervalSeconds; }
    public void setPollIntervalSeconds(Integer pollIntervalSeconds) { this.pollIntervalSeconds = pollIntervalSeconds; }
    public String getWebhookTokenEnc() { return webhookTokenEnc; }
    public void setWebhookTokenEnc(String webhookTokenEnc) { this.webhookTokenEnc = webhookTokenEnc; }
    public String getWebhookCallbackPath() { return webhookCallbackPath; }
    public void setWebhookCallbackPath(String webhookCallbackPath) { this.webhookCallbackPath = webhookCallbackPath; }
    public Date getCreateTime() { return createTime; }
    public void setCreateTime(Date createTime) { this.createTime = createTime; }
    public Date getUpdateTime() { return updateTime; }
    public void setUpdateTime(Date updateTime) { this.updateTime = updateTime; }
    public Integer getIsDeleted() { return isDeleted; }
    public void setIsDeleted(Integer isDeleted) { this.isDeleted = isDeleted; }
}
