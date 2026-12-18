package com.proxy.persistence;

import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.proxy.app.Constants;
import com.proxy.app.Constants.Status;
import com.proxy.persistence.mongodb.DownlinkMessageRepository;
import com.proxy.persistence.mongodb.SendFailureMessageRepository;
import com.proxy.persistence.mongodb.model.DownlinkMessage;
import com.proxy.persistence.mongodb.model.SendFailureMessage;
import com.proxy.utils.HexConvert;

@org.springframework.context.annotation.Profile("mongo")
@Service
public class DownlinkMessageServiceMongo implements DownlinkMessageService {
	private final Logger logger = LoggerFactory.getLogger(this.getClass());
//	private final Logger failedDownlinkLogger = LoggerFactory.getLogger("failedDownlinkLog");
	
	@Autowired
	DownlinkMessageRepository downlinkMessageRepository;
	
	@Autowired
	SendFailureMessageRepository sendFailureMessageRepository;

	public List<com.proxy.persistence.model.DownlinkMessage> findAllDownlinkMessages(){
		Iterator<DownlinkMessage> downlinkMessages = downlinkMessageRepository.findAll().iterator();
		if (downlinkMessages != null) {
			if (!downlinkMessages.hasNext())
				return null;
			
			List<com.proxy.persistence.model.DownlinkMessage> results = new ArrayList<com.proxy.persistence.model.DownlinkMessage>();
			while (downlinkMessages.hasNext()) {
				DownlinkMessage mongoMessage = downlinkMessages.next();
				
				results.add(mongoMessage.toDownlinkMessage());
			}
			return results;
		} else {
			return null;
		}
	}
	
	public List<com.proxy.persistence.model.DownlinkMessage> findAllDownlinkMessagesExceptStatus(Status p_status){
		List<DownlinkMessage> downlinkMessages = downlinkMessageRepository.queryAllDownlinkMessagesExceptStatus(p_status);
		
		int size = downlinkMessages == null ? 0 : downlinkMessages.size();
		List<com.proxy.persistence.model.DownlinkMessage> results = new ArrayList<com.proxy.persistence.model.DownlinkMessage>();
		for(int i = 0; i < size; i++) {
			DownlinkMessage h2Message = downlinkMessages.get(i);
			results.add(h2Message.toDownlinkMessage());
		}
		return results;
	}

	public List<com.proxy.persistence.model.DownlinkMessage> findAllDownlinkMessagesExceptStatus(Status p_status, Date since){
		List<DownlinkMessage> downlinkMessages = downlinkMessageRepository.queryAllDownlinkMessagesExceptStatusSince(p_status, since);
		
		int size = downlinkMessages == null ? 0 : downlinkMessages.size();
		List<com.proxy.persistence.model.DownlinkMessage> results = new ArrayList<com.proxy.persistence.model.DownlinkMessage>();
		for(int i = 0; i < size; i++) {
			results.add(downlinkMessages.get(i).toDownlinkMessage());
		}
		return results;
	}

	public int failExpiredDownlinkMessages(Date expireBefore){
		return downlinkMessageRepository.updateExpiredDownlinkMessagesFailed(expireBefore);
	}
	
	public List<com.proxy.persistence.model.DownlinkMessage> findGatewayDownlinkMessagesExceptStatus(String vin,Status p_status){
		List<DownlinkMessage> downlinkMessages = downlinkMessageRepository.queryGatewayDownlinkMessagesExceptStatus(vin, p_status);
		
		int size = downlinkMessages == null ? 0 : downlinkMessages.size();
		List<com.proxy.persistence.model.DownlinkMessage> results = new ArrayList<com.proxy.persistence.model.DownlinkMessage>();
		for(int i = 0; i < size; i++) {
			DownlinkMessage h2Message = downlinkMessages.get(i);
			results.add(h2Message.toDownlinkMessage());
		}
		return results;
	}

	public List<com.proxy.persistence.model.DownlinkMessage> findAllDownlinkMessagesWithStatus(Status p_status){
		List<DownlinkMessage> downlinkMessages = downlinkMessageRepository.queryAllDownlinkMessagesWithStatus(p_status);
		
		int size = downlinkMessages == null ? 0 : downlinkMessages.size();
		List<com.proxy.persistence.model.DownlinkMessage> results = new ArrayList<com.proxy.persistence.model.DownlinkMessage>();
		for(int i = 0; i < size; i++) {
			DownlinkMessage h2Message = downlinkMessages.get(i);
			results.add(h2Message.toDownlinkMessage());
		}
		return results;
	}

	public com.proxy.persistence.model.DownlinkMessage getDownlinkMessageByMessageId(String gatewayIdentifier, long messageId){
		DownlinkMessage msg = downlinkMessageRepository.getDownlinkMessageByMessageId(gatewayIdentifier, messageId);
		return msg == null ? null : msg.toDownlinkMessage();
	}
	
	@Transactional
	public com.proxy.persistence.model.DownlinkMessage updateDownlinkMessage(com.proxy.persistence.model.DownlinkMessage downlinkSendStatus) {
		synchronized(this) {
			DownlinkMessage status  = downlinkMessageRepository.getDownlinkMessageByMessageId(downlinkSendStatus.getGatewayId(), downlinkSendStatus.getMessageId());
			if (status == null) {
				status = new DownlinkMessage();
				status = status.fromDownlinkMessage(downlinkSendStatus);
				status = downlinkMessageRepository.save(status);
				return status.toDownlinkMessage();
			} else {
				status.setGatewayId(downlinkSendStatus.getGatewayId());
				status.setEventId(downlinkSendStatus.getEventId());
				status.setServiceType(downlinkSendStatus.getServiceType());
				status.setMessageBytes(downlinkSendStatus.getMessageBytes());
				status.setMessageId(downlinkSendStatus.getMessageId());
				status.setStatus(downlinkSendStatus.getStatus());
				status.setResendCount(downlinkSendStatus.getResendCount());
				status.setIp(downlinkSendStatus.getIp());
				status.setPort(downlinkSendStatus.getPort());
				//status.setMessageTime(downlinkSendStatus.getMessageTime());
				status.setSendTime(downlinkSendStatus.getSendTime());
				status =  downlinkMessageRepository.save(status);
				return status.toDownlinkMessage();
			}
		}
	}
	
	@Transactional
	public int  deleteDownlinkMessageByMessageId(String gatewayIdentifier, long messageId) {
		return downlinkMessageRepository.deleteDownlinkMessageByMessageId(gatewayIdentifier, messageId);
	}
	
	@Transactional
	public int deleteAllAckDownlinkMessage() {
		return downlinkMessageRepository.deleteAllAckDownlinkMessage(Status.ACKNOWLEDGED);
	}
	
	public List<com.proxy.persistence.model.DownlinkMessage> queryAllNotAckRecords() {
		List<DownlinkMessage> msgs =  downlinkMessageRepository.queryAllNotAckRecords(Status.SENT);
		if (msgs == null || msgs.size() == 0)
			return null;
		List<com.proxy.persistence.model.DownlinkMessage> results = new ArrayList<com.proxy.persistence.model.DownlinkMessage>();
		for(int i = 0; i < msgs.size(); i++) {
			results.add(msgs.get(i).toDownlinkMessage());
		}
		return results;
	}
	
	public List<com.proxy.persistence.model.DownlinkMessage> queryAllDownlinkMessages() {
		List<DownlinkMessage> msgs =  downlinkMessageRepository.queryAllDownlinkMessages();
		if (msgs == null || msgs.size() == 0)
			return null;
		List<com.proxy.persistence.model.DownlinkMessage> results = new ArrayList<com.proxy.persistence.model.DownlinkMessage>();
		for(int i = 0; i < msgs.size(); i++) {
			results.add(msgs.get(i).toDownlinkMessage());
		}
		return results;
	}
	
	@Transactional
	public int deleteOverResendMessages(int resendCount){
		synchronized(this) {
			List<DownlinkMessage> overResendRecords = downlinkMessageRepository.queryOverResendMessages(resendCount);
			
			int len = (overResendRecords == null ? 0 : overResendRecords.size());
			for (int i = 0; i < len; i ++) {
//				failedDownlinkLogger.error("Error: downlink message will be ignored due to exceed the resend times, message information: ");
//				failedDownlinkLogger.error("vin:"+  overResendRecords.get(i).getGatewayIdentifier());
//				failedDownlinkLogger.error("messageId :  " + overResendRecords.get(i).getMessageId());
//				failedDownlinkLogger.error("service type :  " + overResendRecords.get(i).getServiceType());
//				failedDownlinkLogger.error("eventId :  " + overResendRecords.get(i).getEventId());
//				failedDownlinkLogger.error("data :  " + HexConvert.toHexString(overResendRecords.get(i).getMessageBytes()));

				logger.error("Error: downlink message will be ignored due to exceed the resend times, message information: ");
				logger.error("Gateway      :"+  overResendRecords.get(i).getGatewayId());
				logger.error("MessageId    :" + overResendRecords.get(i).getMessageId());
				logger.error("Service type :" + overResendRecords.get(i).getServiceType());
				logger.error("EventId      :" + overResendRecords.get(i).getEventId());
				logger.error("Data         :" + HexConvert.toHexString(overResendRecords.get(i).getMessageBytes()));
				
				SendFailureMessage sendFailureMessage = new SendFailureMessage();
				sendFailureMessage.setGatewayId(overResendRecords.get(i).getGatewayId());
				sendFailureMessage.setServiceType(-1);
				sendFailureMessage.setSourceServiceType(overResendRecords.get(i).getServiceType());
				//sendFailureMessage.setServiceVersion(serviceVersion);
				sendFailureMessage.setEventId(overResendRecords.get(i).getEventId());
				sendFailureMessage.setMessageId(overResendRecords.get(i).getMessageId());
				sendFailureMessage.setIp(overResendRecords.get(i).getIp());
				sendFailureMessage.setPort(overResendRecords.get(i).getPort());
				sendFailureMessage.setErrorCode(Constants.SEND_FAILURE_ERROR_CODE_MULTIPLE_SEND_FAILURE);
				sendFailureMessage.setErrorMessage("Downlink message will be ignored due to exceed the resend times:" + resendCount);
				sendFailureMessageRepository.save(sendFailureMessage);
			}
			return downlinkMessageRepository.deleteOverResendMessages(resendCount);
		}
	}
}
