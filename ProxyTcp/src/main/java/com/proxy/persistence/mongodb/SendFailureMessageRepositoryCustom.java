package com.proxy.persistence.mongodb;

import java.util.List;

import com.proxy.persistence.mongodb.model.SendFailureMessage;

public interface SendFailureMessageRepositoryCustom{
	public SendFailureMessage getSendFailureMessageByMessageId(String gatewayIdentifier, long messageId);
	public int  deleteSendFailureMessageByMessageId(String gatewayIdentifier, long messageId);
	public List<SendFailureMessage> queryAllSendFailureMessages();
}
