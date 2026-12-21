package com.iot.platform.service.task;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.model.GatewayTask;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.repository.gateway.GatewayTaskRepository;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.gateway.GatewayUplinkFeedbackService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class TaskConfigReportProtocolServiceTest {

    @Test
    public void upsertsGatewayTaskFromConfigReport() throws Exception {
        GatewayTaskRepository repository = mock(GatewayTaskRepository.class);
        when(repository.findAll(any())).thenReturn(Collections.emptyList());
        TaskConfigUplinkPersistenceService persistence = new TaskConfigUplinkPersistenceService(repository);
        GatewayUplinkFeedbackService feedback = mock(GatewayUplinkFeedbackService.class);
        TaskConfigReportProtocolService service = new TaskConfigReportProtocolService(feedback, persistence);

        UplinkMessage message = new UplinkMessage();
        message.setGatewayId("GW1");
        message.setServiceType(34);
        message.setEventId(3401);
        JsonNode decoded = new ObjectMapper().readTree(
                "{\"taskCount\":1,\"tasks\":[{\"taskId\":2,\"enabled\":1,\"triggerType\":1,"
                        + "\"triggerTime\":{\"hour\":6,\"minute\":30,\"second\":0},"
                        + "\"triggerSize\":1,\"triggers\":[{\"joinType\":1,\"nodeId\":\"NODE1\","
                        + "\"channel\":1,\"compareType\":2,\"value\":50}],"
                        + "\"actionSize\":1,\"actions\":[{\"nodeId\":\"NODE1\",\"channel\":2,"
                        + "\"action\":1,\"value\":9}]}]}");
        message.setServiceDataDecoded(decoded);

        ProcessResult result = service.process(message);

        assertEquals(1, result.getProcessed());
        ArgumentCaptor<GatewayTask> captor = ArgumentCaptor.forClass(GatewayTask.class);
        verify(repository).save(captor.capture());
        GatewayTask saved = captor.getValue();
        assertEquals(2, saved.getTaskNo().intValue());
        assertTrue(saved.getEnabled());
        assertEquals("TIME", saved.getTriggerType());
        assertEquals("06:30:00", saved.getTriggerTime());
        assertTrue(saved.getTriggers().contains("NODE1"));
        assertTrue(saved.getActions().contains("\"action\":1"));
        assertEquals("PENDING", saved.getDeployStatus());
        verify(feedback).markCommandFeedback("GW1", 34, decoded, 3401);
        verify(feedback, never()).recordSnapshot(any(), anyInt(), any(), any(), any());
    }
}
