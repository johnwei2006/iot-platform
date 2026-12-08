package com.proxy.persistence;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.proxy.persistence.mongodb.UplinkMessageRepository;
import com.proxy.persistence.mongodb.model.UplinkMessage;

@org.springframework.context.annotation.Profile("mongo")
@Service
public class UplinkMessageServiceMongo implements UplinkMessageService {
	@Autowired
	UplinkMessageRepository uplinkMessageStatusRespository;
	
	public com.proxy.persistence.model.UplinkMessage getUplinkMessageById(String identifier, long messageId){
		UplinkMessage msg =  uplinkMessageStatusRespository.queryUplinkMessage(identifier, messageId);
		return msg == null ? null : msg.toUplinkMessage();
	}

	public com.proxy.persistence.model.UplinkMessage getUplinkMessageByEventId(String deviceId, long eventId){
		UplinkMessage msg = uplinkMessageStatusRespository.queryUplinkMessageByEventId(deviceId, eventId);
		return msg == null ? null : msg.toUplinkMessage();
	}

	@Override
	public boolean tryClaimUplinkMessage(com.proxy.persistence.model.UplinkMessage uplink) {
		if (uplink.getDedupKey() == null) {
			uplink.setDedupKey(com.proxy.persistence.model.UplinkMessage.buildDedupKey(
					uplink.getDeviceId(), uplink.getEventId(), uplink.getMessageId()));
		}
		if (uplink.getEventId() > 0) {
			if (getUplinkMessageByEventId(uplink.getDeviceId(), uplink.getEventId()) != null) {
				return false;
			}
		} else if (getUplinkMessageById(uplink.getDeviceId(), uplink.getMessageId()) != null) {
			return false;
		}
		return uplinkMessageStatusRespository.tryClaimUplinkMessage(uplink);
	}

	@Override
	public boolean markUplinkMessagePublished(String dedupKey) {
		return uplinkMessageStatusRespository.markUplinkMessagePublished(dedupKey);
	}

	@Override
	public int deleteUplinkMessageByDedupKey(String dedupKey) {
		return uplinkMessageStatusRespository.deleteUplinkMessageByDedupKey(dedupKey);
	}

	@Override
	public List<com.proxy.persistence.model.UplinkMessage> queryPendingUplinkMessages() {
		List<UplinkMessage> entities = uplinkMessageStatusRespository.queryPendingUplinkMessages();
		if (entities == null || entities.isEmpty()) {
			return new ArrayList<>();
		}
		List<com.proxy.persistence.model.UplinkMessage> results = new ArrayList<>();
		for (UplinkMessage entity : entities) {
			results.add(entity.toUplinkMessage());
		}
		return results;
	}
	
	@Transactional
	public int saveUplinkMessage(com.proxy.persistence.model.UplinkMessage uplink){
		return  uplinkMessageStatusRespository.saveUplinkMessage(uplink);
	}

	@Transactional
	public int deleteUplinkMessageStatus(String identifier, long messageId){
		UplinkMessage status  = uplinkMessageStatusRespository.queryUplinkMessage(identifier, messageId);
		if (status != null) {
			return uplinkMessageStatusRespository.deleteUplinkMessage(identifier, messageId);
		} else {
			return 0;
		}
	}

	@Transactional
	public int deleteUplinkMessageStatusByVehicle(String identifier){
		return uplinkMessageStatusRespository.deleteUplinkMessageByVehicle(identifier);
	}

	@Transactional
	public int deleteUplinkMessageLaterThanTime(Date receivedTime) {
		return uplinkMessageStatusRespository.deleteUplinkMessageLaterThanTime(receivedTime);
	}

	public List<com.proxy.persistence.model.UplinkMessage> queryAllUplinkMessages(){
		List<UplinkMessage> msgs = uplinkMessageStatusRespository.queryAllUplinkMessages();
		if (msgs == null || msgs.size() == 0)
			return null;
		List<com.proxy.persistence.model.UplinkMessage> results = new ArrayList<com.proxy.persistence.model.UplinkMessage>();
		for (int i = 0; i < msgs.size(); i++) {
			results.add(msgs.get(i).toUplinkMessage());
		}
		return results;
	}
}
