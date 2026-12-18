package com.proxy.persistence;

import java.util.Date;
import java.util.List;

import com.proxy.persistence.model.UplinkMessage;

/**
 * 上行消息存储接口。Mongo 与 H2 两种实现各自 {@code @Profile} 注入唯一 Bean。
 */
public interface UplinkMessageService {
	UplinkMessage getUplinkMessageById(String identifier, long messageId);

	UplinkMessage getUplinkMessageByEventId(String gatewayId, long eventId);

	/** 原子去重占位；同一 dedupKey 只有第一次返回 true。 */
	boolean tryClaimUplinkMessage(UplinkMessage uplink);

	/** 发布成功后把 PENDING 占位确认为 PUBLISHED。 */
	boolean markUplinkMessagePublished(String dedupKey);

	/** 发布失败时删除占位，允许设备重传重新处理。 */
	int deleteUplinkMessageByDedupKey(String dedupKey);

	/** 查询残留的 PENDING 占位，供补偿发布。 */
	List<UplinkMessage> queryPendingUplinkMessages();

	int saveUplinkMessage(UplinkMessage uplink);

	int deleteUplinkMessageStatus(String identifier, long messageId);

	int deleteUplinkMessageStatusByGateway(String identifier);

	int deleteUplinkMessageLaterThanTime(Date receivedTime);

	List<UplinkMessage> queryAllUplinkMessages();
}
