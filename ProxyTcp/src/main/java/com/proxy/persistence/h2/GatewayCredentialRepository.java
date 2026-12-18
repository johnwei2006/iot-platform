package com.proxy.persistence.h2;

import java.util.Date;

import org.springframework.data.repository.CrudRepository;
import org.springframework.stereotype.Repository;

import com.proxy.persistence.h2.model.GatewayCredential;

@Repository
public interface GatewayCredentialRepository extends CrudRepository<GatewayCredential, Long> {

	GatewayCredential findByGatewayId(String gatewayId);

	void deleteByGatewayId(String gatewayId);
}
