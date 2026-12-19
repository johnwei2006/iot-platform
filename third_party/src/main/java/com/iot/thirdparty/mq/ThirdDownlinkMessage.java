package com.iot.thirdparty.mq;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** third.downlink 契约（platform_java → third_party），见 DESIGN.md §4.2。 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ThirdDownlinkMessage {

    private String vendorCode;
    private int eventId;
    private String gatewayCode;
    private String nodeCode;
    private String deviceCode;
    private String externalDeviceId;
    private Integer channel;
    private String action;
    private Integer value;
    private String createdBy;
    private Integer timeoutSeconds;

    public String getVendorCode() { return vendorCode; }
    public void setVendorCode(String vendorCode) { this.vendorCode = vendorCode; }
    public int getEventId() { return eventId; }
    public void setEventId(int eventId) { this.eventId = eventId; }
    public String getGatewayCode() { return gatewayCode; }
    public void setGatewayCode(String gatewayCode) { this.gatewayCode = gatewayCode; }
    public String getNodeCode() { return nodeCode; }
    public void setNodeCode(String nodeCode) { this.nodeCode = nodeCode; }
    public String getDeviceCode() { return deviceCode; }
    public void setDeviceCode(String deviceCode) { this.deviceCode = deviceCode; }
    public String getExternalDeviceId() { return externalDeviceId; }
    public void setExternalDeviceId(String externalDeviceId) { this.externalDeviceId = externalDeviceId; }
    public Integer getChannel() { return channel; }
    public void setChannel(Integer channel) { this.channel = channel; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public Integer getValue() { return value; }
    public void setValue(Integer value) { this.value = value; }
    public String getCreatedBy() { return createdBy; }
    public void setCreatedBy(String createdBy) { this.createdBy = createdBy; }
    public Integer getTimeoutSeconds() { return timeoutSeconds; }
    public void setTimeoutSeconds(Integer timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }
}
