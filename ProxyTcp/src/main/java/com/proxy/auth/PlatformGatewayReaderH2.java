package com.proxy.auth;

import java.util.Date;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import com.proxy.persistence.h2.GatewayCredentialRepository;
import com.proxy.persistence.h2.model.GatewayCredential;

/**
 * H2 模式网关凭据读取：读取本地 GatewayCredential 表。
 * 密钥通过 REST 运维接口 POST /api/gateway/credentials 录入。
 */
@Service
@Profile("h2")
public class PlatformGatewayReaderH2 implements PlatformGatewayReader {

	@Autowired
	private GatewayCredentialRepository gatewayCredentialRepository;

	@Override
	public String getAuthSecret(String gatewayId) {
		GatewayCredential credential = gatewayCredentialRepository.findByGatewayId(gatewayId);
		return credential == null ? null : credential.getAuthSecret();
	}

	@Override
	public boolean upsertAuthSecret(String gatewayId, String secret) {
		GatewayCredential credential = gatewayCredentialRepository.findByGatewayId(gatewayId);
		if (credential == null) {
			credential = new GatewayCredential();
			credential.setGatewayId(gatewayId);
		}
		credential.setAuthSecret(secret);
		credential.setUpdatedAt(new Date());
		gatewayCredentialRepository.save(credential);
		return true;
	}
}
