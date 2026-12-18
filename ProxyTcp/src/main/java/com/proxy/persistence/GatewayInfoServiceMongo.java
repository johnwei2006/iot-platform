package com.proxy.persistence;

import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.proxy.persistence.mongodb.GatewayInfoRepository;
import com.proxy.persistence.mongodb.model.GatewayInfo;

@org.springframework.context.annotation.Profile("mongo")
@Service
public class GatewayInfoServiceMongo implements GatewayInfoService {
	@Autowired
	GatewayInfoRepository gatewayStatusRepository;
	
	private Lock lock = new ReentrantLock();
	
	public com.proxy.persistence.model.GatewayInfo queryGatewayInfo(String identifier){
		GatewayInfo info = gatewayStatusRepository.queryGatewayInfo(identifier);
		return info == null ? null : info.toGatewayInfo();
	}
	
	public com.proxy.persistence.model.GatewayInfo getGatewayInfoByIp(String ip, int port) {
		GatewayInfo info = gatewayStatusRepository.getGatewayInfoByIp(ip, port);
		return info == null ? null : info.toGatewayInfo();
	}
	
	@Transactional
	public int updateGatewayStatus(com.proxy.persistence.model.GatewayInfo gatewayStatus) {
		try {
			lock.lock();
			
			GatewayInfo status  = gatewayStatusRepository.queryGatewayInfo(gatewayStatus.getGatewayId());
			if (status == null) {
				status = GatewayInfo.fromGatewayInfo(gatewayStatus);
				gatewayStatusRepository.save(status);
				return 1;
			} else {
				status.setIp(gatewayStatus.getIp());
				status.setPort(gatewayStatus.getPort());
				status.setLastConnectedTime(gatewayStatus.getLastConnectedTime());
				status.setStatus(gatewayStatus.getStatus());
				status.setTransportProtocol(gatewayStatus.getTransportProtocol());
				status.setTransportProtocolVersion(gatewayStatus.getTransportProtocolVersion());
				status.setGatewayId(gatewayStatus.getGatewayId());
				return gatewayStatusRepository.updateGatewayStatus(status);
			}
		} finally {
			lock.unlock();
		}
	}
	
	public List<com.proxy.persistence.model.GatewayInfo> getAllGatewayInfo(){
		Sort sort = Sort.by(Sort.Direction.ASC, "lastConnectedTime");
		Iterator<GatewayInfo> s = gatewayStatusRepository.findAll(sort).iterator();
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
	
	public int deleteGatewayInfo(String gatewayId) {
		return gatewayStatusRepository.deleteGatewayInfoById(gatewayId);
	}
}
