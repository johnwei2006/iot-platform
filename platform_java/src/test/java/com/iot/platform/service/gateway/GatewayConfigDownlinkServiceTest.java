package com.iot.platform.service.gateway;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.constant.GatewayProtocolConstants;
import com.iot.platform.mq.DownlinkMessage;
import com.iot.platform.model.GatewayCommandLog;
import com.iot.platform.repository.gateway.GatewayCommandLogRepository;
import com.iot.platform.repository.gateway.GatewayConfigSnapshotRepository;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.downlink.DownlinkHandler;
import com.iot.platform.service.protocol.DownlinkProtocolService;
import com.iot.platform.service.protocol.ProtocolDownlinkServiceRegistry;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class GatewayConfigDownlinkServiceTest {

    @Test
    public void sendsConfigThroughRegistryAndLogsCorrelationFields() {
        CapturingHandler handler = new CapturingHandler();
        MemoryLogRepository repository = new MemoryLogRepository();
        GatewayConfigService configService = mock(GatewayConfigService.class);
        GatewayConfigDownlinkService service = new GatewayConfigDownlinkService(repository,
                registryFor(GatewayProtocolConstants.GATEWAY_CONFIG, handler), configService);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("loraFreqGroup", 2);

        GatewayCommandLog log = service.send("GW1", "GW1", GatewayProtocolConstants.GATEWAY_CONFIG,
                "RADIO", payload, "req-1", "tester");

        assertEquals(1, handler.messages.size());
        DownlinkMessage sent = handler.messages.get(0);
        assertEquals("GW1", sent.getGatewayId());
        assertEquals(9, sent.getServiceType());
        assertNotNull(sent.getServiceDataDecoded());
        assertEquals(2, sent.getServiceDataDecoded().path("loraFreqGroup").asInt());
        assertEquals("req-1", sent.getRequestId());
        assertEquals("RADIO", sent.getCommandType());
        assertEquals("GW1", sent.getGatewayCode());
        assertEquals("tester", sent.getCreatedBy());
        assertNotNull(log.getEventId());
        assertTrue(log.getEventId() > 0);
        assertEquals(log.getEventId(), sent.getEventId());
        assertEquals(0, sent.getMessageId(), "messageId 应由 ProxyTcp 生成");
        assertEquals(GatewayCommandLog.PENDING, log.getStatus());
        assertNotNull(log.getSentAt());
        assertSame(log, repository.byRequest.get("req-1"));
        verify(configService).savePending(eq("GW1"), eq(payload));
        verify(configService).markSent("GW1");
    }

    @Test
    public void reusesCommandForSameRequestId() {
        CapturingHandler handler = new CapturingHandler();
        MemoryLogRepository repository = new MemoryLogRepository();
        GatewayConfigService configService = mock(GatewayConfigService.class);
        GatewayConfigDownlinkService service = new GatewayConfigDownlinkService(repository,
                registryFor(GatewayProtocolConstants.GATEWAY_REBOOT, handler), configService);

        GatewayCommandLog first = service.reboot("GW1", "GW1", 1, "reboot-1", "tester");
        GatewayCommandLog second = service.reboot("GW1", "GW1", 1, "reboot-1", "tester");

        assertSame(first, second);
        assertEquals(1, handler.messages.size());
        assertEquals(99, handler.messages.get(0).getServiceType());
        assertTrue(handler.messages.get(0).getServiceDataDecoded().path("action").asInt() == 1);
        verify(configService, never()).savePending(anyString(), any());
    }

    @Test
    public void rebootCommandCompletesOnSendBecauseProtocolHasNoResponse() {
        CapturingHandler handler = new CapturingHandler();
        MemoryLogRepository repository = new MemoryLogRepository();
        GatewayConfigService configService = mock(GatewayConfigService.class);
        GatewayConfigDownlinkService service = new GatewayConfigDownlinkService(repository,
                registryFor(GatewayProtocolConstants.GATEWAY_REBOOT, handler), configService);

        GatewayCommandLog log = service.reboot("GW1", "GW1", 1, "reboot-complete", "tester");

        assertEquals(GatewayCommandLog.SUCCESS, log.getStatus());
        assertEquals("SUCCESS", log.getResult());
        assertEquals("downlink sent without business response", log.getReason());
        assertNotNull(log.getFinishedAt());
        assertNotNull(log.getSentAt());
        assertEquals(1, handler.messages.size());
        assertEquals(99, handler.messages.get(0).getServiceType());
        assertEquals(1, handler.messages.get(0).getServiceDataDecoded().path("action").asInt());
    }

    @Test
    public void allowsEmptyPayloadForEmptyProtocol() {
        CapturingHandler handler = new CapturingHandler();
        MemoryLogRepository repository = new MemoryLogRepository();
        GatewayConfigService configService = mock(GatewayConfigService.class);
        int serviceType = ServiceType.GATEWAY_CONFIG_QUERY.getCode();
        GatewayConfigDownlinkService service = new GatewayConfigDownlinkService(repository,
                registryFor(serviceType, handler), configService);

        GatewayCommandLog log = service.send("GW1", "GW1", serviceType, "CONFIG_QUERY",
                Collections.emptyMap(), "query-1", "tester");

        assertEquals(1, handler.messages.size());
        assertNotNull(handler.messages.get(0).getServiceDataDecoded());
        assertTrue(handler.messages.get(0).getServiceDataDecoded().isEmpty());
        assertSame(log, repository.byRequest.get("query-1"));
    }

    @Test
    public void marksCommandFailedWhenPublishThrows() {
        FailingHandler handler = new FailingHandler("broker down");
        MemoryLogRepository repository = new MemoryLogRepository();
        GatewayConfigService configService = mock(GatewayConfigService.class);
        GatewayConfigDownlinkService service = new GatewayConfigDownlinkService(repository,
                registryFor(GatewayProtocolConstants.GATEWAY_CONFIG, handler), configService);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("loraFreqGroup", 2);

        assertThrows(RuntimeException.class, () -> service.send("GW1", "GW1",
                GatewayProtocolConstants.GATEWAY_CONFIG, "RADIO", payload, "req-fail", "tester"));

        GatewayCommandLog failed = repository.byRequest.get("req-fail");
        assertNotNull(failed);
        assertEquals(GatewayCommandLog.FAILED, failed.getStatus());
        assertNotNull(failed.getFinishedAt());
        assertTrue(failed.getReason().contains("broker down"));
        verify(configService).markFailed("GW1");
        verify(configService, never()).markSent(anyString());
    }

    @Test
    public void feedbackMatchesCommandByEventId() {
        CapturingHandler handler = new CapturingHandler();
        MemoryLogRepository repository = new MemoryLogRepository();
        GatewayConfigService configService = mock(GatewayConfigService.class);
        GatewayConfigDownlinkService service = new GatewayConfigDownlinkService(repository,
                registryFor(GatewayProtocolConstants.GATEWAY_CONFIG, handler), configService);
        GatewayCommandLog log = service.send("GW1", "GW1", GatewayProtocolConstants.GATEWAY_CONFIG,
                "RADIO", Map.of("loraFreqGroup", 2), "req-feedback", "tester");
        JsonNode decoded = new ObjectMapper().createObjectNode().put("result", "SUCCESS");
        GatewayUplinkFeedbackService feedback = new GatewayUplinkFeedbackService(
                mock(GatewayConfigSnapshotRepository.class), repository, configService);

        feedback.markCommandFeedback("GW1", 10, decoded, log.getEventId());

        assertEquals(GatewayCommandLog.SUCCESS, log.getStatus());
        assertEquals("SUCCESS", log.getResult());
        assertNotNull(log.getFinishedAt());
    }

    @Test
    public void eventIdsStayInPositiveIntRange() {
        CapturingHandler handler = new CapturingHandler();
        MemoryLogRepository repository = new MemoryLogRepository();
        GatewayConfigService configService = mock(GatewayConfigService.class);
        GatewayConfigDownlinkService service = new GatewayConfigDownlinkService(repository,
                registryFor(GatewayProtocolConstants.GATEWAY_CONFIG, handler), configService);

        for (int i = 0; i < 50; i++) {
            GatewayCommandLog log = service.send("GW1", "GW1", GatewayProtocolConstants.GATEWAY_CONFIG,
                    "RADIO", Map.of("loraFreqGroup", 2), "range-" + i, "tester");
            assertTrue(log.getEventId() > 0 && log.getEventId() <= Integer.MAX_VALUE);
        }
    }

    @Test
    public void repeatedFeedbackWithEventIdDoesNotCloseAnotherPendingCommand() throws Exception {
        CapturingHandler handler = new CapturingHandler();
        MemoryLogRepository repository = new MemoryLogRepository();
        GatewayConfigService configService = mock(GatewayConfigService.class);
        GatewayConfigDownlinkService downlink = new GatewayConfigDownlinkService(repository,
                registryFor(GatewayProtocolConstants.GATEWAY_CONFIG, handler), configService);
        GatewayCommandLog target = downlink.send("GW1", "GW1", GatewayProtocolConstants.GATEWAY_CONFIG,
                "RADIO", Map.of("loraFreqGroup", 2), "req-target", "tester");
        GatewayCommandLog other = downlink.send("GW1", "GW1", GatewayProtocolConstants.GATEWAY_CONFIG,
                "RADIO", Map.of("loraFreqGroup", 3), "req-other", "tester");
        JsonNode decoded = new ObjectMapper().createObjectNode()
                .put("result", "SUCCESS")
                .put("requestId", "req-other");
        GatewayUplinkFeedbackService feedback = new GatewayUplinkFeedbackService(
                mock(GatewayConfigSnapshotRepository.class), repository, configService);

        feedback.markCommandFeedback("GW1", 10, decoded, target.getEventId());

        assertEquals(GatewayCommandLog.SUCCESS, target.getStatus());
        assertEquals(GatewayCommandLog.PENDING, other.getStatus());

        feedback.markCommandFeedback("GW1", 10, decoded, target.getEventId());
        assertEquals(GatewayCommandLog.PENDING, other.getStatus(),
                "终态重传不得按 serviceType-1 兜底关闭其它命令");

        feedback.markCommandFeedback("GW1", 10,
                new ObjectMapper().createObjectNode().put("result", "SUCCESS"), 0);
        assertEquals(GatewayCommandLog.PENDING, other.getStatus(),
                "无 eventId 的反馈不得按 serviceType-1 兜底关闭其它命令");
    }

    private static ProtocolDownlinkServiceRegistry registryFor(int serviceType, DownlinkHandler handler) {
        DownlinkProtocolService protocol = mock(DownlinkProtocolService.class);
        when(protocol.serviceType()).thenReturn(ServiceType.of(serviceType));
        doAnswer(invocation -> {
            handler.handle(invocation.getArgument(0));
            return ProcessResult.success(1, 0);
        }).when(protocol).process(any(DownlinkMessage.class));
        return new ProtocolDownlinkServiceRegistry(List.of(protocol));
    }

    private static class CapturingHandler implements DownlinkHandler {
        private final List<DownlinkMessage> messages = new ArrayList<>();

        @Override
        public String name() { return "capture"; }

        @Override
        public void handle(DownlinkMessage message) { messages.add(message); }
    }

    private static class FailingHandler implements DownlinkHandler {
        private final String message;

        private FailingHandler(String message) { this.message = message; }

        @Override
        public String name() { return "failing"; }

        @Override
        public void handle(DownlinkMessage message) { throw new RuntimeException(this.message); }
    }

    private static class MemoryLogRepository implements GatewayCommandLogRepository {
        private final Map<String, GatewayCommandLog> byId = new LinkedHashMap<>();
        private final Map<String, GatewayCommandLog> byRequest = new LinkedHashMap<>();
        private final Map<Integer, GatewayCommandLog> byEvent = new LinkedHashMap<>();

        @Override
        public List<GatewayCommandLog> findAll(Wrapper<GatewayCommandLog> wrapper) {
            return new ArrayList<>(byId.values());
        }

        @Override
        public GatewayCommandLog findByRequestId(String requestId) { return byRequest.get(requestId); }

        @Override
        public GatewayCommandLog findByEventId(int eventId) { return byEvent.get(eventId); }

        @Override
        public GatewayCommandLog save(GatewayCommandLog log) {
            byId.put(log.getId(), log);
            if (log.getRequestId() != null) byRequest.put(log.getRequestId(), log);
            if (log.getEventId() != null) byEvent.put(log.getEventId(), log);
            return log;
        }
    }
}
