package com.proxy.persistence.mongodb;

import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import com.proxy.persistence.mongodb.model.GatewayInfo;

@Repository
public interface GatewayInfoRepository extends MongoRepository<GatewayInfo, String>, GatewayInfoRepositoryCustom {
}
