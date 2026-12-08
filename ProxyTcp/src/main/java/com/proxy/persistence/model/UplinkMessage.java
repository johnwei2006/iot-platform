package com.proxy.persistence.model;

import java.util.Date;

public class UplinkMessage {

	private String deviceId;

	private long messageId;

	private long eventId;

	private Date receivedTime;

	/** 去重占位键：eventId>0 按 eventId，否则按 messageId；已包含 deviceId。 */
	private String dedupKey;

	/** MQ 发布状态：PENDING=已占位待发布/待补偿，PUBLISHED=发布已确认。 */
	public static final String PUBLISH_STATUS_PENDING = "PENDING";
	public static final String PUBLISH_STATUS_PUBLISHED = "PUBLISHED";

	private String publishStatus;

	/** PENDING 记录中保存待发布 ServiceRequest 的 JSON，供补偿重试使用。 */
	private String serviceRequestJson;

	public static String buildDedupKey(String deviceId, long eventId, long messageId) {
		String businessKey = eventId > 0 ? "E:" + eventId : "M:" + messageId;
		return (deviceId == null ? "" : deviceId) + "|" + businessKey;
	}

	public String getDeviceId() {
		return deviceId;
	}

	public void setDeviceId(String deviceId) {
		this.deviceId = deviceId;
	}

	public long getMessageId() {
		return messageId;
	}

	public void setMessageId(long m_messageId) {
		this.messageId = m_messageId;
	}

	public long getEventId() {
		return eventId;
	}

	public void setEventId(long eventId) {
		this.eventId = eventId;
	}

	public Date getReceivedTime() {
		return receivedTime;
	}

	public void setReceivedTime(Date receivedTime) {
		this.receivedTime = receivedTime;
	}

	public String getDedupKey() {
		return dedupKey;
	}

	public void setDedupKey(String dedupKey) {
		this.dedupKey = dedupKey;
	}

	public String getPublishStatus() {
		return publishStatus;
	}

	public void setPublishStatus(String publishStatus) {
		this.publishStatus = publishStatus;
	}

	public String getServiceRequestJson() {
		return serviceRequestJson;
	}

	public void setServiceRequestJson(String serviceRequestJson) {
		this.serviceRequestJson = serviceRequestJson;
	}
}
