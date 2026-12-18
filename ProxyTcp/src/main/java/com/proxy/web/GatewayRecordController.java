package com.proxy.web;

import java.util.HashMap;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.proxy.auth.PlatformGatewayReader;
import com.proxy.persistence.GatewayRecordService;

/**
 * 网关认证记录查询接口（供 web_vue3 管理端使用）。
 */
@RestController
@RequestMapping("/api/gateway")
public class GatewayRecordController {

	@Autowired
	private GatewayRecordService gatewayRecordService;

	@Autowired
	private PlatformGatewayReader platformGatewayReader;

	/** 网关连接/重连记录分页查询 */
	@GetMapping("/reconnect-records")
	public Map<String, Object> reconnectRecords(
			@RequestParam(required = false) String gatewayId,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		Map<String, Object> response = new HashMap<String, Object>();
		response.put("total", gatewayRecordService.countReconnectRecords(gatewayId));
		response.put("page", page);
		response.put("size", size);
		response.put("records", gatewayRecordService.queryReconnectRecords(gatewayId, page, size));
		return response;
	}

	/** 网关 token 申请记录分页查询 */
	@GetMapping("/token-requests")
	public Map<String, Object> tokenRequests(
			@RequestParam(required = false) String gatewayId,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size) {
		Map<String, Object> response = new HashMap<String, Object>();
		response.put("total", gatewayRecordService.countTokenRequestRecords(gatewayId));
		response.put("page", page);
		response.put("size", size);
		response.put("records", gatewayRecordService.queryTokenRequestRecords(gatewayId, page, size));
		return response;
	}

	/** 录入/更新网关预共享密钥（h2→本地 GatewayCredential 表；mongo→proxy.gateway_credential） */
	@PostMapping("/credentials")
	public Map<String, Object> upsertCredential(@RequestBody Map<String, String> body) {
		Map<String, Object> response = new HashMap<String, Object>();
		String gatewayId = body == null ? null : body.get("gatewayId");
		String secret = body == null ? null : body.get("authSecret");
		if (gatewayId == null || gatewayId.trim().isEmpty() || secret == null || secret.trim().isEmpty()) {
			response.put("success", false);
			response.put("message", "gatewayId and authSecret are required");
			return response;
		}
		try {
			platformGatewayReader.upsertAuthSecret(gatewayId.trim(), secret.trim());
			response.put("success", true);
			response.put("message", "credential saved");
		} catch (Exception e) {
			response.put("success", false);
			response.put("message", e.getMessage());
		}
		return response;
	}
}
