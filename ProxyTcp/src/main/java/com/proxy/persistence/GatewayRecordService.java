package com.proxy.persistence;

import java.util.List;

import com.proxy.persistence.model.GatewayReconnectRecord;
import com.proxy.persistence.model.GatewayTokenRequestRecord;

/**
 * 网关重连记录 / token 申请记录存储接口。
 */
public interface GatewayRecordService {

	void saveReconnectRecord(String gatewayId, String ip, int port, String type);

	void saveTokenRequestRecord(String gatewayId, String ip, int port, String result, String tokenHex);

	/** gatewayId 为 null 时查询全部；按时间倒序分页 */
	List<GatewayReconnectRecord> queryReconnectRecords(String gatewayId, int page, int size);

	List<GatewayTokenRequestRecord> queryTokenRequestRecords(String gatewayId, int page, int size);

	long countReconnectRecords(String gatewayId);

	long countTokenRequestRecords(String gatewayId);
}
