package com.iot.platform.service.task;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.model.GatewayTask;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.repository.gateway.GatewayTaskRepository;
import com.iot.platform.service.gateway.GatewayUplinkFeedbackService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Collections;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class TaskListResponseProtocolServiceTest {

    @Test
    public void appliesTaskFeedbackAndRecordsSnapshot() throws Exception {
        GatewayTaskRepository taskRepository = mock(GatewayTaskRepository.class);
        GatewayTask task = new GatewayTask();
        task.setId("T1");
        task.setGatewayCode("GW1");
        task.setTaskNo(1);
        task.setDeployStatus("PENDING");
        when(taskRepository.findAll(any())).thenReturn(Collections.singletonList(task));
        GatewayUplinkFeedbackService feedback = mock(GatewayUplinkFeedbackService.class);
        TaskListResponseProtocolService service =
                new TaskListResponseProtocolService(taskRepository, feedback);

        UplinkMessage message = new UplinkMessage();
        message.setGatewayId("GW1");
        message.setServiceType(38);
        message.setEventId(2601);
        JsonNode decoded = new ObjectMapper().readTree(
                "{\"taskCount\":1,\"tasks\":[{\"taskId\":1,\"result\":1,\"message\":\"bad task\"}]}");
        message.setServiceDataDecoded(decoded);

        service.process(message);

        ArgumentCaptor<GatewayTask> captor = ArgumentCaptor.forClass(GatewayTask.class);
        verify(taskRepository).save(captor.capture());
        assertEquals("FAILED", captor.getValue().getDeployStatus());
        assertEquals("bad task", captor.getValue().getFeedbackMsg());
        verify(feedback).recordSnapshot(eq("GW1"), eq(38), eq("TASK"), eq(decoded), any(Date.class));
        verify(feedback).markCommandFeedback(eq("GW1"), eq(38), eq(decoded), eq(2601));
    }

    @Test
    public void prefersTopLevelMessageForFeedback() throws Exception {
        GatewayTaskRepository taskRepository = mock(GatewayTaskRepository.class);
        GatewayTask task = new GatewayTask();
        task.setId("T1");
        task.setGatewayCode("GW1");
        task.setTaskNo(1);
        when(taskRepository.findAll(any())).thenReturn(Collections.singletonList(task));
        TaskListResponseProtocolService service = new TaskListResponseProtocolService(
                taskRepository, mock(GatewayUplinkFeedbackService.class));

        UplinkMessage message = new UplinkMessage();
        message.setGatewayId("GW1");
        message.setServiceType(38);
        message.setServiceDataDecoded(new ObjectMapper().readTree(
                "{\"message\":\"top-level\",\"taskCount\":1,\"tasks\":[{\"taskId\":1,\"result\":0,"
                        + "\"message\":\"nested\"}]}"));
        service.process(message);

        ArgumentCaptor<GatewayTask> captor = ArgumentCaptor.forClass(GatewayTask.class);
        verify(taskRepository).save(captor.capture());
        assertEquals("SUCCESS", captor.getValue().getDeployStatus());
        assertEquals("top-level", captor.getValue().getFeedbackMsg());
    }
}
