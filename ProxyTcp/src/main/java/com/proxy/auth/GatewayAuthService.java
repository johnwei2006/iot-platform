package com.proxy.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.ConcurrentHashMap;

import com.fasterxml.jackson.databind.node.ObjectNode;

import jakarta.annotation.PostConstruct;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.proxy.model.CommonTransportMessage;
import com.proxy.persistence.DeviceInfoService;
import com.proxy.persistence.GatewayRecordService;
import com.proxy.persistence.GatewayTokenStoreService;
import com.proxy.persistence.model.DeviceInfo;
import com.proxy.utils.HexConvert;

/**
 * 网关认证核心服务：校验 gateway_id + 预共享密钥、签发/验证 4 字节 token、
 * 维护连接会话（连接断开即失效，重连必须重新认证）、记录重连与 token 申请记录。
 */
@Service
public class GatewayAuthService {

	private final Logger logger = LoggerFactory.getLogger(this.getClass());

	@Autowired
	private PlatformDeviceReader platformDeviceReader;

	@Autowired
	private GatewayTokenStoreService gatewayTokenStoreService;

	@Autowired
	private GatewayRecordService gatewayRecordService;

	@Autowired
	private DeviceInfoService deviceInfoService;

	/**
	 * 上行 token 校验总开关（gateway.auth.token-check-enabled，默认 true）。
	 * 关闭后所有上行跳过 token/会话/IP 校验，仅供本地联调；生产必须保持 true。
	 */
	@Value("${gateway.auth.token-check-enabled:true}")
	private boolean tokenCheckEnabled = true;

	/** 是否启用上行 token 校验 */
	public boolean isTokenCheckEnabled() {
		return tokenCheckEnabled;
	}

	/**
	 * 测试用万能 token：配置 gateway.auth.master-token，支持 4 字符 ASCII 或 8 位十六进制；
	 * 置空即关闭。该 token 绕过会话/IP/端口校验，仅用于联调测试，生产环境务必置空。
	 */
	@Value("${gateway.auth.master-token:}")
	private String masterTokenConfig;

	/** 已解析的万能 token（null 表示未启用） */
	private byte[] masterToken;

	@PostConstruct
	public void initMasterToken() {
		String value = masterTokenConfig == null ? "" : masterTokenConfig.trim();
		if (value.isEmpty()) {
			logger.info("Gateway master token is disabled");
			return;
		}
		byte[] parsed;
		try {
			if (value.length() == CommonTransportMessage.TOKEN_LENGTH * 2
					&& value.matches("(?i)[0-9a-f]+")) {
				parsed = HexConvert.fromHexString(value);
			} else {
				parsed = value.getBytes(StandardCharsets.US_ASCII);
			}
		} catch (Exception e) {
			logger.warn("Invalid gateway.auth.master-token (must be 4 ASCII chars or 8 hex chars): " + value);
			return;
		}
		if (parsed.length != CommonTransportMessage.TOKEN_LENGTH || isAllZero(parsed)) {
			logger.warn("Invalid gateway.auth.master-token (must decode to exactly 4 non-zero bytes): " + value);
			return;
		}
		masterToken = parsed;
		logger.warn("!!! GATEWAY MASTER TOKEN ENABLED (TEST ONLY) !!! token(hex)="
				+ HexConvert.toHexString(masterToken) + " — disable via gateway.auth.master-token= before production");
	}

	/** 是否为测试用万能 token */
	public boolean isMasterToken(byte[] token) {
		return masterToken != null && token != null && token.length == masterToken.length
				&& MessageDigest.isEqual(masterToken, token);
	}

	/** deviceId -> 已认证会话（ip:port） */
	private final ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<String, Session>();

	/** "ip:port" -> deviceId，用于断开时定位设备与连接事件去重 */
	private final ConcurrentHashMap<String, String> connectionDevices = new ConcurrentHashMap<String, String>();

	/** 已认证会话 */
	public static class Session {
		public String ip;
		public int port;

		Session(String ip, int port) {
			this.ip = ip;
			this.port = port;
		}
	}

	/** 认证结果 */
	public static class AuthResult {
		public boolean success;
		public int code;
		public byte[] token;
	}

	/** 网关 TCP 连接事件转发平台的交换机与路由键（platform 消费落 iot_gateway_online_log）。 */
	static final String CONNECTION_EVENT_EXCHANGE = "iot.exchange";
	static final String CONNECTION_EVENT_ROUTING_KEY = "proxy.connection";

	private static final String EVENT_ONLINE = "ONLINE";
	private static final String EVENT_OFFLINE = "OFFLINE";

	/** 网关 TCP 连接/断开事件发布；为 null（单测/未注入）时跳过发布。 */
	@Autowired(required = false)
	private RabbitTemplate rabbitTemplate;

	private final ObjectMapper eventMapper = new ObjectMapper();

	/**
	 * 发布网关 TCP 连接事件到平台（iot.exchange / proxy.connection）。
	 * 发布失败只记日志，不影响收发主链路；ONLINE 由 recordConnection 的连接去重保证单连接单事件。
	 */
	private void publishConnectionEvent(String deviceId, String ip, int port, String eventType, String connectType) {
		if (rabbitTemplate == null) {
			return;
		}
		try {
			ObjectNode node = eventMapper.createObjectNode();
			node.put("deviceId", deviceId);
			node.put("ip", ip);
			node.put("port", port);
			node.put("eventType", eventType);
			if (connectType != null && !connectType.isEmpty()) {
				node.put("connectType", connectType);
			}
			node.put("eventTime", System.currentTimeMillis());
			rabbitTemplate.convertAndSend(CONNECTION_EVENT_EXCHANGE, CONNECTION_EVENT_ROUTING_KEY,
					eventMapper.writeValueAsString(node));
			logger.info("Gateway connection event published: deviceId=" + deviceId + ", eventType=" + eventType
					+ (connectType == null ? "" : ", connectType=" + connectType) + ", ip=" + ip + ":" + port);
		} catch (Exception e) {
			logger.error("Failed to publish gateway connection event: deviceId=" + deviceId
					+ ", eventType=" + eventType + ", error=" + e.getMessage());
		}
	}

	/**
	 * 处理网关认证请求：校验已入库网关的预共享密钥，成功则签发新 token（旧 token 作废）。
	 */
	public AuthResult handleAuthRequest(String deviceId, byte[] serviceData, String ip, int port) {
		AuthResult result = new AuthResult();
		result.success = false;
		String resultStr;
		try {
			String secret = extractSecret(serviceData);
			String storedSecret = platformDeviceReader.getAuthSecret(deviceId);
			if (storedSecret == null || storedSecret.isEmpty()) {
				result.code = GatewayAuthConstants.AUTH_RESULT_UNKNOWN_DEVICE;
				resultStr = "UNKNOWN_DEVICE";
				logger.warn("Gateway auth failed, device not registered: deviceId=" + deviceId);
			} else if (secret == null || !constantTimeEquals(secret, storedSecret.trim())) {
				result.code = GatewayAuthConstants.AUTH_RESULT_INVALID_SECRET;
				resultStr = "INVALID_SECRET";
				logger.warn("Gateway auth failed, invalid secret: deviceId=" + deviceId + ", ip=" + ip + ":" + port);
			} else {
				byte[] token = gatewayTokenStoreService.issueToken(deviceId);
				result.success = true;
				result.code = GatewayAuthConstants.AUTH_RESULT_SUCCESS;
				result.token = token;
				resultStr = "SUCCESS";
				sessions.put(deviceId, new Session(ip, port));
				connectionDevices.put(ip + ":" + port, deviceId);
				logger.info("Gateway auth success: deviceId=" + deviceId + ", ip=" + ip + ":" + port
						+ ", token=" + HexConvert.toHexString(token));
			}
		} catch (Exception e) {
			result.code = GatewayAuthConstants.AUTH_RESULT_ERROR;
			resultStr = "ERROR";
			logger.error("Gateway auth error: deviceId=" + deviceId + ", error=" + e.getMessage(), e);
		}
		try {
			gatewayRecordService.saveTokenRequestRecord(deviceId, ip, port, resultStr,
					result.token == null ? null : HexConvert.toHexString(result.token));
		} catch (Exception e) {
			logger.error("Failed to save token request record: deviceId=" + deviceId + ", error=" + e.getMessage());
		}
		return result;
	}

	/**
	 * 记录连接事件：同一 TCP 连接只记录一次；设备此前已存在会话/在线记录则记为 RECONNECT，否则 FIRST。
	 */
	public void recordConnection(String deviceId, String ip, int port) {
		String connKey = ip + ":" + port;
		String previous = connectionDevices.putIfAbsent(connKey, deviceId);
		if (previous != null) {
			return;
		}
		try {
			String type;
			if (sessions.containsKey(deviceId)) {
				type = GatewayAuthConstants.CONNECT_TYPE_RECONNECT;
			} else {
				DeviceInfo deviceInfo = deviceInfoService.queryDeviceInfo(deviceId);
				type = deviceInfo == null ? GatewayAuthConstants.CONNECT_TYPE_FIRST
						: GatewayAuthConstants.CONNECT_TYPE_RECONNECT;
			}
			gatewayRecordService.saveReconnectRecord(deviceId, ip, port, type);
			logger.info("Gateway " + type + " connection: deviceId=" + deviceId + ", ip=" + ip + ":" + port);
			// 连接去重后转发 ONLINE 事件到平台（FIRST/RECONNECT 随事件携带）
			publishConnectionEvent(deviceId, ip, port, EVENT_ONLINE, type);
		} catch (Exception e) {
			logger.error("Failed to save reconnect record: deviceId=" + deviceId + ", error=" + e.getMessage());
		}
	}

	/**
	 * 校验上行报文 token：会话存在、连接匹配且 token 与当前有效 token 一致。
	 */
	public boolean validateToken(String deviceId, byte[] token, String ip, int port) {
		// 联调开关：关闭校验后一律放行（每次调用打一次 warn，便于发现误配置）
		if (!tokenCheckEnabled) {
			logger.warn("Gateway token check DISABLED (gateway.auth.token-check-enabled=false, TEST ONLY): deviceId="
					+ deviceId + ", ip=" + ip + ":" + port);
			return true;
		}
		// 测试万能 token：无需认证会话，也无需匹配来源 IP/端口
		if (isMasterToken(token)) {
			logger.debug("Gateway uplink accepted via master token (TEST ONLY): deviceId=" + deviceId
					+ ", ip=" + ip + ":" + port);
			return true;
		}
		if (token == null || isAllZero(token)) {
			return false;
		}
		Session session = sessions.get(deviceId);
		if (session == null) {
			return false;
		}
		if (!session.ip.equals(ip) || session.port != port) {
			return false;
		}
		byte[] active = gatewayTokenStoreService.getActiveToken(deviceId);
		if (active == null) {
			return false;
		}
		return MessageDigest.isEqual(active, token);
	}

	/**
	 * TCP 连接断开：清除会话并作废该网关 token（重连后必须重新认证）。
	 */
	public void onChannelClosed(String ip, int port) {
		String deviceId = connectionDevices.remove(ip + ":" + port);
		if (deviceId == null) {
			return;
		}
		Session session = sessions.get(deviceId);
		if (session != null && session.ip.equals(ip) && session.port == port) {
			sessions.remove(deviceId);
		}
		// 本地 DeviceInfo 落离线：/DeviceInfos 与重发判断不再把断线设备当作在线
		try {
			DeviceInfo deviceInfo = deviceInfoService.queryDeviceInfo(deviceId);
			if (deviceInfo != null) {
				deviceInfo.setStatus(DeviceInfo.STATUS_OFFLINE);
				deviceInfoService.updateDeviceStatus(deviceInfo);
				logger.info("Gateway device status marked OFFLINE: deviceId={}, ip={}, port={}", deviceId, ip, port);
			}
		} catch (Exception e) {
			logger.error("Failed to mark gateway device OFFLINE: deviceId={}, error={}", deviceId, e.getMessage(), e);
		}
		// 断开即记下线：已知网关的 TCP 断开转发平台（未发过任何上行的裸连接无 deviceId，不记录）
		publishConnectionEvent(deviceId, ip, port, EVENT_OFFLINE, null);
		try {
			gatewayTokenStoreService.invalidateTokens(deviceId);
			logger.info("Gateway connection closed, session removed and token invalidated: deviceId=" + deviceId);
		} catch (Exception e) {
			logger.error("Failed to invalidate tokens for deviceId=" + deviceId + ", error=" + e.getMessage());
		}
	}

	/** 该网关当前是否已认证（存在有效会话） */
	public boolean hasActiveSession(String deviceId) {
		return sessions.containsKey(deviceId);
	}

	/**
	 * 获取网关当前有效 token（下行报文填充用）。
	 * @return token 字节；未认证返回 null（编码时填全 0）
	 */
	public byte[] getTokenForDownlink(String deviceId) {
		byte[] active = gatewayTokenStoreService.getActiveToken(deviceId);
		if (active != null) {
			return active;
		}
		// 未认证设备（测试客户端）下行填充万能 token，便于端到端联调
		return masterToken;
	}

	private String extractSecret(byte[] serviceData) {
		if (serviceData == null || serviceData.length == 0) {
			return null;
		}
		int end = Math.min(serviceData.length, GatewayAuthConstants.AUTH_SECRET_MAX_LENGTH);
		while (end > 0 && serviceData[end - 1] == 0) {
			end--;
		}
		return new String(serviceData, 0, end, StandardCharsets.US_ASCII).trim();
	}

	private boolean isAllZero(byte[] bytes) {
		for (byte b : bytes) {
			if (b != 0) {
				return false;
			}
		}
		return true;
	}

	/** 常量时间字符串比较，防时序攻击 */
	private boolean constantTimeEquals(String a, String b) {
		return MessageDigest.isEqual(a.getBytes(StandardCharsets.US_ASCII), b.getBytes(StandardCharsets.US_ASCII));
	}
}
