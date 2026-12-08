package com.proxy.persistence.mongodb;

import java.util.Date;
import java.util.List;

import com.proxy.persistence.mongodb.model.UplinkMessage;

public interface UplinkMessageRepositoryCustom {
	public UplinkMessage queryUplinkMessage(String deviceId, long messageId);

	public UplinkMessage queryUplinkMessageByEventId(String deviceId, long eventId);
	
	public int saveUplinkMessage(com.proxy.persistence.model.UplinkMessage uplink);

	/** 原子去重占位；重复键返回 false。 */
	public boolean tryClaimUplinkMessage(com.proxy.persistence.model.UplinkMessage uplink);

	public boolean markUplinkMessagePublished(String dedupKey);

	public int deleteUplinkMessageByDedupKey(String dedupKey);

	public List<UplinkMessage> queryPendingUplinkMessages();

	public int deleteUplinkMessage(String deviceId, long messageId);

	public int deleteUplinkMessageByVehicle(String deviceId);
	
	public int deleteUplinkMessageLaterThanTime(Date receivedTime);

	public List<UplinkMessage> queryAllUplinkMessages();
	
}
