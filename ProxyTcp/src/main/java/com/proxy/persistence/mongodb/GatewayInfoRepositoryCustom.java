package com.proxy.persistence.mongodb;

import java.util.Date;
import java.util.List;

import com.proxy.persistence.mongodb.model.GatewayInfo;

public interface GatewayInfoRepositoryCustom{
    //void ping();
	public GatewayInfo queryGatewayInfo(String identifier);
	public GatewayInfo getGatewayInfoByIp(String ip, int port);
	public int updateGatewayStatus(GatewayInfo gatewayStatus);
	public List<GatewayInfo> getAllGatewayInfo();
	public List<GatewayInfo> queryGatewayInfoNotLaterThan(Date activeTime);
	public int deleteGatewayInfoById(String gatewayId);
}
