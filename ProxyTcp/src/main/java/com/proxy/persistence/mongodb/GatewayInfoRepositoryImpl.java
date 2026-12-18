package com.proxy.persistence.mongodb;

import java.util.Date;
import java.util.List;
import jakarta.annotation.Resource;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.context.annotation.Profile;

import com.mongodb.client.result.DeleteResult;
import com.mongodb.client.result.UpdateResult;
import com.proxy.persistence.mongodb.model.GatewayInfo;

@Service
@Profile("mongo")
public class GatewayInfoRepositoryImpl implements GatewayInfoRepositoryCustom{
	
    @Resource
    private MongoOperations mongoTemplate;

    public GatewayInfo queryGatewayInfo(String identifier) {
        Query query = new Query(Criteria.where("gatewayId").is(identifier));
        List<GatewayInfo> gateways = mongoTemplate.find(query, GatewayInfo.class);
        return (gateways == null || gateways.size() == 0) ? null : gateways.get(0);
	}
	public GatewayInfo getGatewayInfoByIp(String ip, int port) {
        Query query = new Query(Criteria.where("ip").is(ip).and("port").is(port));
        
        List<GatewayInfo> gateways = mongoTemplate.find(query, GatewayInfo.class);
        return gateways != null ? gateways.get(0) : null;
	}

	public List<GatewayInfo> queryGatewayInfoNotLaterThan(Date activeTime) {
        Query query = new Query(Criteria.where("lastConnectedTime").gt(activeTime));
        return mongoTemplate.find(query, GatewayInfo.class);
	}

	public int updateGatewayStatus(GatewayInfo status) {
		Query query = new Query(Criteria.where("gatewayId").is(status.getGatewayId()));

		Update update = new Update();
		update.set("ip", status.getIp());
		update.set("lastConnectedTime", status.getLastConnectedTime());
		update.set("port", status.getPort());
		update.set("status", status.getStatus());
		update.set("transportProtocol", status.getTransportProtocol());
		update.set("transportProtocolVersion", status.getTransportProtocolVersion());

		UpdateResult result = mongoTemplate.updateMulti(query, update, GatewayInfo.class);
		return (int)result.getModifiedCount();
	}
	public List<GatewayInfo> getAllGatewayInfo(){
        return mongoTemplate.findAll(GatewayInfo.class);
	}
	
	public int deleteGatewayInfoById(String gatewayId) {
		Query query = new Query(Criteria.where("gatewayId").is(gatewayId));
		DeleteResult result = mongoTemplate.remove(query, GatewayInfo.class);
		return (int)result.getDeletedCount();
	}
}
