package com.proxy.persistence.mongodb.model;

import java.util.Date;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;

public class UplinkMessage {
	@Id
	private ObjectId id;	

	private String gatewayId;

	private long messageId;

	private long eventId;

	private Date receivedTime;

	/** 去重占位键；历史数据无该字段，不参与稀疏唯一索引。 */
	private String dedupKey;

	private String publishStatus;

	private String serviceRequestJson;

	public String getGatewayId() {
		return gatewayId;
	}

	public void setGatewayId(String gatewayId) {
		this.gatewayId = gatewayId;
	}

	public ObjectId getId() {
		return id;
	}

	public void setId(ObjectId id) {
		this.id = id;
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

	public com.proxy.persistence.model.UplinkMessage toUplinkMessage() {
		com.proxy.persistence.model.UplinkMessage result = new com.proxy.persistence.model.UplinkMessage();
		result.setMessageId(messageId);
		result.setEventId(eventId);
		result.setReceivedTime(receivedTime);
		result.setGatewayId(gatewayId);
		result.setDedupKey(dedupKey);
		result.setPublishStatus(publishStatus);
		result.setServiceRequestJson(serviceRequestJson);
		return result;
	}
	
	public static UplinkMessage fromUplinkMessage(com.proxy.persistence.model.UplinkMessage uplink) {
		UplinkMessage result = new UplinkMessage();
		result.setMessageId(uplink.getMessageId());
		result.setEventId(uplink.getEventId());
		result.setReceivedTime(uplink.getReceivedTime());
		result.setGatewayId(uplink.getGatewayId());
		result.setDedupKey(uplink.getDedupKey() != null ? uplink.getDedupKey()
				: com.proxy.persistence.model.UplinkMessage.buildDedupKey(
						uplink.getGatewayId(), uplink.getEventId(), uplink.getMessageId()));
		result.setPublishStatus(uplink.getPublishStatus() != null ? uplink.getPublishStatus()
				: com.proxy.persistence.model.UplinkMessage.PUBLISH_STATUS_PUBLISHED);
		result.setServiceRequestJson(uplink.getServiceRequestJson());
		return result;
	}
}
