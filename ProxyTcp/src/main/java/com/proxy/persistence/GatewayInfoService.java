package com.proxy.persistence;

import java.util.Date;
import java.util.List;

import com.proxy.persistence.model.GatewayInfo;

/**
 * 设备信息存储接口。Mongo 与 H2 两种实现各自 {@code @Profile} 注入唯一 Bean。
 */
public interface GatewayInfoService {
	GatewayInfo queryGatewayInfo(String identifier);

	GatewayInfo getGatewayInfoByIp(String ip, int port);

	int updateGatewayStatus(GatewayInfo gatewayStatus);

	List<GatewayInfo> getAllGatewayInfo();

	List<GatewayInfo> queryGatewayInfoNotLaterThan(Date activeTime);

	int deleteGatewayInfo(String gatewayId);
}
