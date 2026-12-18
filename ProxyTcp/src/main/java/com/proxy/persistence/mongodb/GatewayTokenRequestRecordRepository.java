package com.proxy.persistence.mongodb;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

import com.proxy.persistence.mongodb.model.GatewayTokenRequestRecord;

@Repository
public interface GatewayTokenRequestRecordRepository extends MongoRepository<GatewayTokenRequestRecord, String> {

	List<GatewayTokenRequestRecord> findByGatewayIdOrderByRequestTimeDesc(String gatewayId, Pageable pageable);

	long countByGatewayId(String gatewayId);
}
