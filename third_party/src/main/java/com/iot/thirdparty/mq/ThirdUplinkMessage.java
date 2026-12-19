package com.iot.thirdparty.mq;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * third.uplink 消息体（third_party -> platform_java，JSON）。
 * 契约与 platform_java 侧 com.iot.platform.mq.ThirdUplinkMessage 严格一致，改动需两侧同步。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ThirdUplinkMessage {

    public static final String EVENT_READING = "READING";
    public static final String EVENT_FEEDBACK = "FEEDBACK";
    public static final String EVENT_ONLINE = "ONLINE";
    public static final String EVENT_OFFLINE = "OFFLINE";

    private String gatewayCode;
    private String vendorCode;
    private String externalDeviceId;
    private String eventType;
    private long ts;
    private String nodeCode;
    private List<Reading> readings;
    private Feedback feedback;

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Reading {
        private int channel;
        private String sensorCode;
        private double value;

        public Reading() {
        }

        public Reading(int channel, String sensorCode, double value) {
            this.channel = channel;
            this.sensorCode = sensorCode;
            this.value = value;
        }

        public int getChannel() { return channel; }
        public void setChannel(int channel) { this.channel = channel; }
        public String getSensorCode() { return sensorCode; }
        public void setSensorCode(String sensorCode) { this.sensorCode = sensorCode; }
        public double getValue() { return value; }
        public void setValue(double value) { this.value = value; }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Feedback {
        private int eventId;
        private String deviceCode;
        private String nodeCode;
        private Integer channel;
        private Integer channelResult;
        private Integer status;
        private Integer value;
        private String message;

        public int getEventId() { return eventId; }
        public void setEventId(int eventId) { this.eventId = eventId; }
        public String getDeviceCode() { return deviceCode; }
        public void setDeviceCode(String deviceCode) { this.deviceCode = deviceCode; }
        public String getNodeCode() { return nodeCode; }
        public void setNodeCode(String nodeCode) { this.nodeCode = nodeCode; }
        public Integer getChannel() { return channel; }
        public void setChannel(Integer channel) { this.channel = channel; }
        public Integer getChannelResult() { return channelResult; }
        public void setChannelResult(Integer channelResult) { this.channelResult = channelResult; }
        public Integer getStatus() { return status; }
        public void setStatus(Integer status) { this.status = status; }
        public Integer getValue() { return value; }
        public void setValue(Integer value) { this.value = value; }
        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }
    }

    public String getGatewayCode() { return gatewayCode; }
    public void setGatewayCode(String gatewayCode) { this.gatewayCode = gatewayCode; }
    public String getVendorCode() { return vendorCode; }
    public void setVendorCode(String vendorCode) { this.vendorCode = vendorCode; }
    public String getExternalDeviceId() { return externalDeviceId; }
    public void setExternalDeviceId(String externalDeviceId) { this.externalDeviceId = externalDeviceId; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public long getTs() { return ts; }
    public void setTs(long ts) { this.ts = ts; }
    public String getNodeCode() { return nodeCode; }
    public void setNodeCode(String nodeCode) { this.nodeCode = nodeCode; }
    public List<Reading> getReadings() { return readings; }
    public void setReadings(List<Reading> readings) { this.readings = readings; }
    public Feedback getFeedback() { return feedback; }
    public void setFeedback(Feedback feedback) { this.feedback = feedback; }
}
