package com.iot.platform.service.control;

import com.iot.platform.model.ControlLog;
import com.iot.platform.mq.DownlinkMessage;
import com.iot.platform.repository.ControlLogRepository;
import com.iot.platform.service.DownlinkService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 控制记录状态机与下发执行单测（Mockito，无 Spring 上下文）。 */
@ExtendWith(MockitoExtension.class)
class ControlLogStateMachineTest {

    @Mock
    private ControlLogRepository logRepository;

    @Mock
    private DownlinkService downlinkService;

    private ControlExecutionService executionService() {
        return new ControlExecutionService(downlinkService, logRepository,
                null, new com.fasterxml.jackson.databind.ObjectMapper());
    }

    private static ControlLog logOf(String id, String result) {
        ControlLog l = new ControlLog();
        l.setId(id);
        l.setResult(result);
        return l;
    }

    @Test
    void applyFeedbackTransitionsPendingToSuccessOrFailed() {
        when(logRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        ControlLogStateMachine sm = new ControlLogStateMachine(logRepository, executionService());
        ControlLog pending = logOf("l1", ControlExecutionService.RESULT_PENDING);

        assertTrue(sm.applyFeedback(pending, ControlExecutionService.FEEDBACK_OK));
        assertEquals(ControlExecutionService.RESULT_SUCCESS, pending.getResult());
        assertFalse(sm.applyFeedback(pending, ControlExecutionService.FEEDBACK_OK), "final state must not transition again");

        ControlLog failing = logOf("l2", ControlExecutionService.RESULT_PENDING);
        assertTrue(sm.applyFeedback(failing, 2));
        assertEquals(ControlExecutionService.RESULT_FAILED, failing.getResult());
        verify(logRepository, times(2)).save(any());
    }

    @Test
    void aggregateResultCoversAllGroupStates() {
        List<ControlLog> allSuccess = List.of(logOf("1", "SUCCESS"), logOf("2", "SUCCESS"));
        assertEquals(ControlExecutionService.RESULT_SUCCESS, ControlLogStateMachine.aggregateResult(allSuccess));

        List<ControlLog> allFailed = List.of(logOf("1", "FAILED"), logOf("2", "FAILED"));
        assertEquals(ControlExecutionService.RESULT_FAILED, ControlLogStateMachine.aggregateResult(allFailed));

        List<ControlLog> mixed = List.of(logOf("1", "SUCCESS"), logOf("2", "FAILED"));
        assertEquals(ControlExecutionService.RESULT_PARTIAL, ControlLogStateMachine.aggregateResult(mixed));

        List<ControlLog> unsettled = List.of(logOf("1", "SUCCESS"), logOf("2", "PENDING"));
        assertEquals(ControlExecutionService.RESULT_PENDING, ControlLogStateMachine.aggregateResult(unsettled));
    }

    @Test
    void manualDownlinkCreatesPendingLogAndFailureCreatesFailedLog() {
        when(logRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        ControlExecutionService svc = executionService();
        GatewayEntry entry = new GatewayEntry("GW1", "NODE1", 1, "fan 1", "FAN");

        ControlLog ok = svc.executeDevice(entry, "ON", null, null, null,
                ControlExecutionService.SOURCE_MANUAL, null, "ORG");
        assertEquals(ControlExecutionService.RESULT_PENDING, ok.getResult());
        assertEquals("GW1", ok.getDeviceId());
        assertTrue(ok.getEventId() > 0 && ok.getEventId() <= Integer.MAX_VALUE);
        ArgumentCaptor<DownlinkMessage> messageCaptor = ArgumentCaptor.forClass(DownlinkMessage.class);
        verify(downlinkService).send(messageCaptor.capture());
        assertEquals(ok.getEventId(), messageCaptor.getValue().getEventId());

        org.mockito.Mockito.doThrow(new RuntimeException("MQ down")).when(downlinkService).send(any());
        ControlLog bad = svc.executeDevice(entry, "OFF", null, null, null,
                ControlExecutionService.SOURCE_MANUAL, null, "ORG");
        assertEquals(ControlExecutionService.RESULT_FAILED, bad.getResult());
    }

    @Test
    void generatedControlEventIdsStayInPositiveIntRange() {
        ControlExecutionService svc = executionService();
        GatewayEntry entry = new GatewayEntry("GW1", "NODE1", 1, "fan 1", "FAN");

        for (int i = 0; i < 50; i++) {
            DownlinkMessage message = svc.buildControlMessage(entry, "ON", null);
            assertTrue(message.getEventId() > 0 && message.getEventId() <= Integer.MAX_VALUE);
        }
    }

    @Test
    void downlinkDeviceIdNormalizedToNodeGatewayCode() {
        com.iot.platform.repository.node.NodeRepository nodeRepository =
                org.mockito.Mockito.mock(com.iot.platform.repository.node.NodeRepository.class);
        com.iot.platform.model.Node node = new com.iot.platform.model.Node();
        node.setNodeCode("b0261216001");
        node.setGatewayCode("30261128001");
        when(nodeRepository.findByNodeCode("b0261216001")).thenReturn(java.util.Optional.of(node));
        ControlExecutionService svc = new ControlExecutionService(downlinkService, logRepository,
                nodeRepository, new com.fasterxml.jackson.databind.ObjectMapper());
        // 前端场景：entry.deviceId 是控制设备编码，节点归属网关才是真正的下行目标
        GatewayEntry entry = new GatewayEntry("b226121600101", "b0261216001", 1, "加水阀", "PUMP");

        DownlinkMessage message = svc.buildControlMessage(entry, "ON", null);

        assertEquals("30261128001", message.getGatewayId());
        assertEquals("b0261216001", message.getNodeId());
    }
}