package com.iot.platform.mq;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * 下行消息 DTO：平台在进程内把 serviceDataDecoded 编码为二进制后直接发布到 proxy.downlink，送网关（ProxyTcp）。
 * wire key 已统一为 gatewayId（与 ProxyTcp ServiceRequest 对齐）；Java 字段名保持 deviceId 不变。
 * 既支持旧的 base64 serviceData，也支持结构化 serviceDataDecoded（由内置编解码服务编码为二进制）。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DownlinkMessage {

    @JsonProperty("gatewayId")
    private String deviceId;
    private String nodeId;
    private int serviceType;
    private int serviceVersion;
    /** 业务数据：原始字节的 base64 字符串 */
    private String serviceData;
    private int serviceDataEncoding;
    private int serviceDataProtocolVersion;
    private int serviceEncryption;
    /** 传输层 ID 由 ProxyTcp 创建；平台下发时保持 0。 */
    private int messageId;
    /** Web/调用方幂等键，同时作为端到端关联 ID透传到 MQ。 */
    private String requestId;
    /** 配置/控制命令类型，例如 RADIO、NODE、REBOOT。 */
    private String commandType;
    /** 业务归属网关编码；为空时回退到 deviceId。 */
    private String gatewayCode;
    /** 操作人，写入命令日志。 */
    private String createdBy;
    /** 平台生成的业务事件 ID；网关响应会回显，用于命令反馈关联。 */
    private int eventId;
    /** 设备事件创建时间（保留原始 JSON 节点，发布时原样透传）。 */
    private JsonNode eventCreationTime;
    /** 结构化业务字段；存在时内置编解码服务会优先用它编码二进制 serviceData */
    private JsonNode serviceDataDecoded;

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

    public String getServiceData() {
        return serviceData;
    }

    public void setServiceData(String serviceData) {
        this.serviceData = serviceData;
    }

    public int getServiceDataEncoding() {
        return serviceDataEncoding;
    }

    public void setServiceDataEncoding(int serviceDataEncoding) {
        this.serviceDataEncoding = serviceDataEncoding;
    }

    public int getServiceDataProtocolVersion() {
        return serviceDataProtocolVersion;
    }

    public void setServiceDataProtocolVersion(int serviceDataProtocolVersion) {
        this.serviceDataProtocolVersion = serviceDataProtocolVersion;
    }

    public int getServiceEncryption() {
        return serviceEncryption;
    }

    public void setServiceEncryption(int serviceEncryption) {
        this.serviceEncryption = serviceEncryption;
    }

    public int getMessageId() { return messageId; }
    public void setMessageId(int messageId) { this.messageId = messageId; }

    public String getRequestId() { return requestId; }
    public void setRequestId(String requestId) { this.requestId = requestId; }

    public String getCommandType() { return commandType; }
    public void setCommandType(String commandType) { this.commandType = commandType; }

    public String getGatewayCode() { return gatewayCode; }
    public void setGatewayCode(String gatewayCode) { this.gatewayCode = gatewayCode; }

    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }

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

    public JsonNode getServiceDataDecoded() {
        return serviceDataDecoded;
    }

    public void setServiceDataDecoded(JsonNode serviceDataDecoded) {
        this.serviceDataDecoded = serviceDataDecoded;
    }
}
