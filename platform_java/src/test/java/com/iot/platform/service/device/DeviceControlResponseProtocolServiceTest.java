package com.iot.platform.service.device;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.model.ControlLog;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.repository.ControlLogRepository;
import com.iot.platform.service.control.ControlExecutionService;
import com.iot.platform.service.control.ControlLogStateMachine;
import com.iot.platform.service.gateway.GatewayUplinkFeedbackService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class DeviceControlResponseProtocolServiceTest {

    @Test
    public void appliesFeedbackToPendingControlLogByEventId() throws Exception {
        ControlLogRepository repository = mock(ControlLogRepository.class);
        ControlLog log = pendingLog("L1", 7001);
        when(repository.findByEventId(7001)).thenReturn(log);
        DeviceControlResponseProtocolService service = service(repository);

        service.process(message(7001));

        verify(repository).findByEventId(7001);
        verify(repository, never()).findAll(any());
        ArgumentCaptor<ControlLog> captor = ArgumentCaptor.forClass(ControlLog.class);
        verify(repository).save(captor.capture());
        assertEquals(ControlExecutionService.RESULT_SUCCESS, captor.getValue().getResult());
        assertEquals(7001, captor.getValue().getEventId());
    }

    @Test
    public void repeatedEventIdFeedbackDoesNotSaveAgain() throws Exception {
        ControlLogRepository repository = mock(ControlLogRepository.class);
        ControlLog log = pendingLog("L1", 7001);
        when(repository.findByEventId(7001)).thenReturn(log);
        DeviceControlResponseProtocolService service = service(repository);
        UplinkMessage message = message(7001);

        service.process(message);
        service.process(message);

        verify(repository, times(2)).findByEventId(7001);
        verify(repository, times(1)).save(any());
        assertEquals(ControlExecutionService.RESULT_SUCCESS, log.getResult());
    }

    @Test
    public void fallsBackToDeviceNodeChannelOnlyWhenEventIdMissing() throws Exception {
        ControlLogRepository repository = mock(ControlLogRepository.class);
        ControlLog first = pendingLog("L1", null);
        ControlLog second = pendingLog("L2", null);
        when(repository.findAll(any())).thenReturn(List.of(first, second));
        DeviceControlResponseProtocolService service = service(repository);

        service.process(message(0));

        verify(repository, never()).findByEventId(anyInt());
        verify(repository).findAll(any());
        verify(repository, times(1)).save(any());
        assertEquals(ControlExecutionService.RESULT_SUCCESS, first.getResult());
        assertEquals(ControlExecutionService.RESULT_PENDING, second.getResult());
    }

    @Test
    public void closesGatewayCommandLogByEventId() throws Exception {
        ControlLogRepository repository = mock(ControlLogRepository.class);
        GatewayUplinkFeedbackService feedbackService = mock(GatewayUplinkFeedbackService.class);
        DeviceControlResponseProtocolService service = service(repository, feedbackService);

        service.process(message(7002));

        ArgumentCaptor<JsonNode> feedback = ArgumentCaptor.forClass(JsonNode.class);
        verify(feedbackService).markCommandFeedback(eq("GW1"), eq(0x1A),
                feedback.capture(), eq(7002));
        assertEquals("SUCCESS", feedback.getValue().path("result").asText());
        assertEquals("device control success", feedback.getValue().path("message").asText());
    }

    private static DeviceControlResponseProtocolService service(ControlLogRepository repository) {
        return service(repository, mock(GatewayUplinkFeedbackService.class));
    }

    private static DeviceControlResponseProtocolService service(ControlLogRepository repository,
                                                                GatewayUplinkFeedbackService feedbackService) {
        return new DeviceControlResponseProtocolService(repository,
                new ControlLogStateMachine(repository, mock(ControlExecutionService.class)),
                feedbackService);
    }

    private static ControlLog pendingLog(String id, Integer eventId) {
        ControlLog log = new ControlLog();
        log.setId(id);
        log.setEventId(eventId);
        log.setDeviceId("GW1");
        log.setNodeId("NODE1");
        log.setChannel(2);
        log.setResult(ControlExecutionService.RESULT_PENDING);
        return log;
    }

    private static UplinkMessage message(int eventId) throws Exception {
        UplinkMessage message = new UplinkMessage();
        message.setGatewayId("GW1");
        message.setServiceType(26);
        message.setEventId(eventId);
        message.setServiceDataDecoded(new ObjectMapper().readTree(
                "{\"nodeId\":\"NODE1\",\"devices\":[{\"channel\":2,\"channelResult\":"
                        + ControlExecutionService.FEEDBACK_OK + "}]}"));
        return message;
    }
}
