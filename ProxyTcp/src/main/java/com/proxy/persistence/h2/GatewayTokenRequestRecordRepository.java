package com.proxy.persistence.h2;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.PagingAndSortingRepository;
import org.springframework.stereotype.Repository;

import com.proxy.persistence.h2.model.GatewayTokenRequestRecord;

@Repository
public interface GatewayTokenRequestRecordRepository
		extends PagingAndSortingRepository<GatewayTokenRequestRecord, Long>,
		org.springframework.data.repository.CrudRepository<GatewayTokenRequestRecord, Long> {

	List<GatewayTokenRequestRecord> findByGatewayIdOrderByRequestTimeDesc(String gatewayId, Pageable pageable);

	long countByGatewayId(String gatewayId);
}
