package com.proxy.persistence;

import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.proxy.persistence.h2.GatewayInfoRepository;
import com.proxy.persistence.h2.model.GatewayInfo;

@org.springframework.context.annotation.Profile("h2")
@Service
public class GatewayInfoServiceH2 implements GatewayInfoService {
	@Autowired
	GatewayInfoRepository gatewayStatusRepository;
	
	private Lock lock = new ReentrantLock();
	
	public com.proxy.persistence.model.GatewayInfo queryGatewayInfo(String identifier){
		GatewayInfo gateway = gatewayStatusRepository.queryGatewayInfoByGatewayId(identifier);
		return gateway == null ? null : gateway.toGatewayInfo();
	}
	
	public com.proxy.persistence.model.GatewayInfo getGatewayInfoByIp(String ip, int port) {
		GatewayInfo gateway = gatewayStatusRepository.getGatewayInfoByIp(ip, port);
		return gateway == null ? null : gateway.toGatewayInfo();
	}
	
	@Transactional
	public int updateGatewayStatus(com.proxy.persistence.model.GatewayInfo gatewayStatus) {
		try {
			lock.lock();
			
			GatewayInfo status  = gatewayStatusRepository.queryGatewayInfoByGatewayId(gatewayStatus.getGatewayId());
			if (status == null) {
				status = GatewayInfo.fromGatewayInfo(gatewayStatus);
				gatewayStatusRepository.save(status);
				return 1;
			} else {
				return gatewayStatusRepository.updateGatewayInfo(gatewayStatus.getGatewayId(), gatewayStatus.getIp(),gatewayStatus.getPort(), gatewayStatus.getStatus(), gatewayStatus.getTransportProtocol(), gatewayStatus.getTransportProtocolVersion(), gatewayStatus.getLastConnectedTime());
			}
		} finally {
			lock.unlock();
		}
	}
	
	public List<com.proxy.persistence.model.GatewayInfo> getAllGatewayInfo(){
		Iterator<GatewayInfo> s = gatewayStatusRepository.findAll().iterator();
		List<com.proxy.persistence.model.GatewayInfo> status = new ArrayList<com.proxy.persistence.model.GatewayInfo>();
		while (s.hasNext()) {
			status.add(s.next().toGatewayInfo());
		}
		return status;
	}
	
	public List<com.proxy.persistence.model.GatewayInfo> queryGatewayInfoNotLaterThan(Date activeTime) {
		List<com.proxy.persistence.model.GatewayInfo> result = new ArrayList<com.proxy.persistence.model.GatewayInfo>();
		List<GatewayInfo> gateways = gatewayStatusRepository.queryGatewayInfoNotLaterThan(activeTime);
		if (gateways == null)
			return null;
		else {
			for (int i = 0; i < gateways.size(); i++) {
				result.add(gateways.get(i).toGatewayInfo());
			}
			return result;
		}
	}
	
	public int deleteGatewayInfo(String gatewayIdentifier) {
		return gatewayStatusRepository.deleteGatewayInfo(gatewayIdentifier);
	}
}
