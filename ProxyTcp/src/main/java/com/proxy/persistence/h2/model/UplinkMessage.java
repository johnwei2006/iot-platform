package com.proxy.persistence.h2.model;

import java.util.Date;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "UplinkMessage")
public class UplinkMessage {
	@Id
	@GeneratedValue(strategy = GenerationType.AUTO)
	@Column(name="id")
	private Integer id;	
	
	@Column(name = "gatewayId")
	private String gatewayId;
	
	@Column(name = "messageId")
	private long messageId;

	@Column(name = "eventId")
	private long eventId;

	@Column(name = "receivedTime")
	private Date receivedTime;

	/** 去重占位键；历史数据为 null，不参与唯一约束。 */
	@Column(name = "dedupKey", unique = true)
	private String dedupKey;

	@Column(name = "publishStatus", length = 16)
	private String publishStatus;

	@Column(name = "serviceRequestJson", length = 16384)
	private String serviceRequestJson;

	public synchronized String getGatewayId() {
		return gatewayId;
	}

	public synchronized void setGatewayId(String gatewayId) {
		this.gatewayId = gatewayId;
	}

	public Integer getId() {
		return id;
	}

	public void setId(Integer id) {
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
