package com.proxy.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.proxy.persistence.GatewayInfoService;
import com.proxy.persistence.GatewayRecordService;
import com.proxy.persistence.model.GatewayInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.doThrow;

/**
 * 网关 TCP 连接事件发布单测：recordConnection 发 ONLINE（FIRST/RECONNECT、连接去重），
 * onChannelClosed 发 OFFLINE；未注入 rabbitTemplate 或未知连接不发布；发布失败不影响主链路。
 */
public class GatewayAuthServiceConnectionEventTest {

	private static final String GATEWAY = "30261203001";

	private GatewayAuthService service;
	private RabbitTemplate rabbitTemplate;

	/** 可切换：null 表示设备库无该网关（FIRST），否则视为已知设备（RECONNECT）。 */
	private volatile GatewayInfo knownGateway;

	private final ObjectMapper mapper = new ObjectMapper();

	@BeforeEach
	public void setUp() throws Exception {
		service = new GatewayAuthService();
		rabbitTemplate = mock(RabbitTemplate.class);
		knownGateway = null;
		setField("rabbitTemplate", rabbitTemplate);
		setField("gatewayInfoService", new GatewayInfoService() {
			@Override public GatewayInfo queryGatewayInfo(String identifier) { return knownGateway; }
			@Override public GatewayInfo getGatewayInfoByIp(String ip, int port) { return null; }
			@Override public int updateGatewayStatus(GatewayInfo gatewayStatus) { return 0; }
			@Override public List<GatewayInfo> getAllGatewayInfo() { return Collections.emptyList(); }
			@Override public List<GatewayInfo> queryGatewayInfoNotLaterThan(Date activeTime) { return Collections.emptyList(); }
			@Override public int deleteGatewayInfo(String gatewayId) { return 0; }
		});
		setField("gatewayRecordService", new GatewayRecordService() {
			@Override public void saveReconnectRecord(String gatewayId, String ip, int port, String type) { }
			@Override public void saveTokenRequestRecord(String gatewayId, String ip, int port, String result, String tokenHex) { }
			@Override public List<com.proxy.persistence.model.GatewayReconnectRecord> queryReconnectRecords(String gatewayId, int page, int size) { return Collections.emptyList(); }
			@Override public List<com.proxy.persistence.model.GatewayTokenRequestRecord> queryTokenRequestRecords(String gatewayId, int page, int size) { return Collections.emptyList(); }
			@Override public long countReconnectRecords(String gatewayId) { return 0; }
			@Override public long countTokenRequestRecords(String gatewayId) { return 0; }
		});
	}

	private void setField(String name, Object value) throws Exception {
		Field field = GatewayAuthService.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(service, value);
	}

	private JsonNode published(int index) throws Exception {
		ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
		verify(rabbitTemplate, times(index + 1)).convertAndSend(
				eq(GatewayAuthService.CONNECTION_EVENT_EXCHANGE),
				eq(GatewayAuthService.CONNECTION_EVENT_ROUTING_KEY), captor.capture());
		return mapper.readTree(captor.getAllValues().get(index));
	}

	@Test
	public void firstConnectionPublishesOnlineEvent() throws Exception {
		service.recordConnection(GATEWAY, "10.0.0.1", 50001);

		JsonNode event = published(0);
		assertEquals(GATEWAY, event.path("gatewayId").asText());
		assertEquals("ONLINE", event.path("eventType").asText());
		assertEquals("FIRST", event.path("connectType").asText());
		assertEquals("10.0.0.1", event.path("ip").asText());
		assertEquals(50001, event.path("port").asInt());
		assertFalse(event.path("eventTime").isNull());
	}

	@Test
	public void knownGatewayConnectionPublishesReconnectType() throws Exception {
		knownGateway = new GatewayInfo();
		knownGateway.setGatewayId(GATEWAY);

		service.recordConnection(GATEWAY, "10.0.0.2", 50002);

		assertEquals("RECONNECT", published(0).path("connectType").asText());
	}

	@Test
	public void sameConnectionIsDeduplicatedToSingleOnlineEvent() {
		service.recordConnection(GATEWAY, "10.0.0.1", 50001);
		service.recordConnection(GATEWAY, "10.0.0.1", 50001);
		service.recordConnection(GATEWAY, "10.0.0.1", 50001);

		verify(rabbitTemplate, times(1)).convertAndSend(anyString(), anyString(), anyString());
	}

	@Test
	public void channelClosedPublishesOfflineEvent() throws Exception {
		service.recordConnection(GATEWAY, "10.0.0.1", 50001);
		service.onChannelClosed("10.0.0.1", 50001);

		JsonNode event = published(1);
		assertEquals(GATEWAY, event.path("gatewayId").asText());
		assertEquals("OFFLINE", event.path("eventType").asText());
		assertEquals("", event.path("connectType").asText(), "OFFLINE 事件不携带 connectType");
		assertEquals("10.0.0.1", event.path("ip").asText());
		assertEquals(50001, event.path("port").asInt());
	}

	@Test
	public void channelClosedMarksGatewayOffline() throws Exception {
		GatewayInfo online = new GatewayInfo();
		online.setGatewayId(GATEWAY);
		online.setIp("10.0.0.1");
		online.setPort(50001);
		online.setStatus(GatewayInfo.STATUS_ONLINE);
		online.setLastConnectedTime(new Date());

		GatewayInfoService mockService = mock(GatewayInfoService.class);
		when(mockService.queryGatewayInfo(GATEWAY)).thenReturn(online);
		setField("gatewayInfoService", mockService);

		service.recordConnection(GATEWAY, "10.0.0.1", 50001);
		service.onChannelClosed("10.0.0.1", 50001);

		ArgumentCaptor<GatewayInfo> captor = ArgumentCaptor.forClass(GatewayInfo.class);
		verify(mockService).updateGatewayStatus(captor.capture());
		assertEquals(GatewayInfo.STATUS_OFFLINE, captor.getValue().getStatus());
		assertEquals("10.0.0.1", captor.getValue().getIp());
		assertEquals(50001, captor.getValue().getPort());
	}

	@Test
	public void unknownConnectionClosePublishesNothing() {
		service.onChannelClosed("10.0.0.9", 60000);

		verifyNoInteractions(rabbitTemplate);
	}

	@Test
	public void missingRabbitTemplateIsSafe() throws Exception {
		setField("rabbitTemplate", null);
		service.recordConnection(GATEWAY, "10.0.0.1", 50001);
		service.onChannelClosed("10.0.0.1", 50001);
	}

	@Test
	public void publishFailureDoesNotBreakConnectionTracking() {
		doThrow(new RuntimeException("mq down"))
				.when(rabbitTemplate).convertAndSend(anyString(), anyString(), anyString());

		service.recordConnection(GATEWAY, "10.0.0.1", 50001);
		// 发布失败不影响连接状态记录：同一连接去重与断开判定仍正常
		service.onChannelClosed("10.0.0.1", 50001);
	}
}
