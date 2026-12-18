package com.iot.platform.mq;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * 上行消息 DTO：平台从 proxy.uplink 消费到的网关上行数据（JSON），在进程内解码后使用。
 * ProxyTcp 侧 wire key 已统一为 gatewayId（deviceId 为部署窗口兼容别名）；
 * Java 字段名保持 deviceId 不变以避免波及业务调用链。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class UplinkMessage {

    @JsonProperty("gatewayId")
    @JsonAlias("deviceId")
    private String deviceId;
    private String nodeId;
    private int serviceType;
    private int serviceVersion;
    private int serviceDataProtocolVersion;
    private int serviceDataEncoding;
    private int serviceEncryption;
    /** 仅用于链路追踪/排障，不参与业务匹配与幂等 */
    private int messageId;
    private int eventId;
    /** 设备事件创建时间（保留原始 JSON 节点，ProxyTcp 侧序列化格式不固定）。 */
    private JsonNode eventCreationTime;
    /** 业务数据：原始字节的 base64 字符串 */
    private String serviceData;
    private long timestamp;

    /** 编解码服务按 serviceType 解码出的结构化业务字段（可为 null：未知协议/解码失败） */
    private JsonNode serviceDataDecoded;
    private String protocolName;
    private String transactionType;
    private String decodeStatus;
    private String decodeError;

    public String getDeviceId() {
        return deviceId;
    }

    public void setDeviceId(String deviceId) {
        this.deviceId = deviceId;
    }

    public String getNodeId() {
        return nodeId;
    }

    public void setNodeId(String nodeId) {
        this.nodeId = nodeId;
    }

    public int getServiceType() {
        return serviceType;
    }

    public void setServiceType(int serviceType) {
        this.serviceType = serviceType;
    }

    public int getServiceVersion() {
        return serviceVersion;
    }

    public void setServiceVersion(int serviceVersion) {
        this.serviceVersion = serviceVersion;
    }

    public int getServiceDataProtocolVersion() {
        return serviceDataProtocolVersion;
    }

    public void setServiceDataProtocolVersion(int serviceDataProtocolVersion) {
        this.serviceDataProtocolVersion = serviceDataProtocolVersion;
    }

    public int getServiceDataEncoding() {
        return serviceDataEncoding;
    }

    public void setServiceDataEncoding(int serviceDataEncoding) {
        this.serviceDataEncoding = serviceDataEncoding;
    }

    public int getServiceEncryption() {
        return serviceEncryption;
    }

    public void setServiceEncryption(int serviceEncryption) {
        this.serviceEncryption = serviceEncryption;
    }

    public int getMessageId() { return messageId; }
    public void setMessageId(int messageId) { this.messageId = messageId; }

    public int getEventId() {
        return eventId;
    }

    public void setEventId(int eventId) {
        this.eventId = eventId;
    }

    public JsonNode getEventCreationTime() {
        return eventCreationTime;
    }

    public void setEventCreationTime(JsonNode eventCreationTime) {
        this.eventCreationTime = eventCreationTime;
    }

    public String getServiceData() {
        return serviceData;
    }

    public void setServiceData(String serviceData) {
        this.serviceData = serviceData;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(long timestamp) {
        this.timestamp = timestamp;
    }

    public JsonNode getServiceDataDecoded() {
        return serviceDataDecoded;
    }

    public void setServiceDataDecoded(JsonNode serviceDataDecoded) {
        this.serviceDataDecoded = serviceDataDecoded;
    }

    public String getProtocolName() {
        return protocolName;
    }

    public void setProtocolName(String protocolName) {
        this.protocolName = protocolName;
    }

    public String getTransactionType() {
        return transactionType;
    }

    public void setTransactionType(String transactionType) {
        this.transactionType = transactionType;
    }

    public String getDecodeStatus() {
        return decodeStatus;
    }

    public void setDecodeStatus(String decodeStatus) {
        this.decodeStatus = decodeStatus;
    }

    public String getDecodeError() {
        return decodeError;
    }

    public void setDecodeError(String decodeError) {
        this.decodeError = decodeError;
    }
}
