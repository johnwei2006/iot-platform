package com.proxy.persistence.h2;

import java.util.Date;
import java.util.List;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
//import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.proxy.persistence.h2.model.GatewayInfo;

@Repository
public interface GatewayInfoRepository extends CrudRepository<GatewayInfo,Long>{

	@Query(value = "select distinct v from GatewayInfo v where v.gatewayId = :gatewayId")
	GatewayInfo queryGatewayInfoByGatewayId(@Param("gatewayId") String gatewayId);
	
	@Query(value = "select distinct v from GatewayInfo v where v.ip = :ip and v.port = :port")
	GatewayInfo getGatewayInfoByIp(@Param("ip") String ip, @Param("port") int port);
	
	@Transactional
	@Modifying
	@Query(value = "update GatewayInfo v set v.ip=:ip,v.port=:port,v.status=:status,v.transportProtocol=:transportProtocol,v.transportProtocolVersion=:transportProtocolVersion,v.lastConnectedTime=:lastConnectedTime where v.gatewayId = :gatewayId")
	int updateGatewayInfo(@Param("gatewayId") String gatewayId, @Param("ip") String ip, @Param("port") int port, @Param("status") int status, @Param("transportProtocol") short transportProtocol, @Param("transportProtocolVersion") short transportProtocolVersion, @Param("lastConnectedTime") Date lastConnectedTime);
	
	@Query(value = "select distinct v from GatewayInfo v where v.lastConnectedTime > :lastConnectedTime")
	public List<GatewayInfo> queryGatewayInfoNotLaterThan(@Param("lastConnectedTime") Date lastConnectedTime);

	@Transactional
	@Modifying
	@Query(value = "delete GatewayInfo v where v.gatewayId = :gatewayId")
	int deleteGatewayInfo(@Param("gatewayId") String gatewayId);
}
