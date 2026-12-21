package com.iot.platform.service.node;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.model.Node;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.repository.node.NodeRepository;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.gateway.GatewayUplinkFeedbackService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Date;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class NodeConfigReportProtocolServiceTest {

    @Test
    public void appliesNodeConfigToIotNodeAndKeepsSnapshot() throws Exception {
        NodeRepository nodeRepository = mock(NodeRepository.class);
        when(nodeRepository.findByNodeCode("NODE1")).thenReturn(Optional.empty());
        NodeConfigUplinkPersistenceService persistence = new NodeConfigUplinkPersistenceService(nodeRepository);
        GatewayUplinkFeedbackService feedback = mock(GatewayUplinkFeedbackService.class);
        NodeConfigReportProtocolService service = new NodeConfigReportProtocolService(feedback, persistence);

        UplinkMessage message = new UplinkMessage();
        message.setGatewayId("GW1");
        message.setServiceType(12);
        message.setEventId(1201);
        JsonNode decoded = new ObjectMapper().readTree(
                "{\"nodeSize\":1,\"nodes\":[{\"nodeType\":2,\"nodeId\":\"NODE1\","
                        + "\"reportInterval\":30,\"sensorCount\":4,\"deviceCount\":2}],"
                        + "\"configTime\":{\"year\":26,\"month\":12,\"date\":21,"
                        + "\"hour\":9,\"minute\":5,\"second\":6}}");
        message.setServiceDataDecoded(decoded);

        ProcessResult result = service.process(message);

        assertEquals(1, result.getProcessed());
        ArgumentCaptor<Node> captor = ArgumentCaptor.forClass(Node.class);
        verify(nodeRepository).save(captor.capture());
        Node saved = captor.getValue();
        assertEquals("NODE1", saved.getNodeCode());
        assertEquals("GW1", saved.getGatewayCode());
        assertEquals(2, saved.getNodeType().intValue());
        assertEquals(30, saved.getReportInterval().intValue());
        assertEquals(4, saved.getSensorCount().intValue());
        assertEquals(2, saved.getDeviceCount().intValue());
        assertEquals("protocol:0x0C", saved.getCreateBy());
        verify(feedback).recordSnapshot(eq("GW1"), eq(12), eq("NODE"), eq(decoded), any(Date.class));
        verify(feedback).markCommandFeedback("GW1", 12, decoded, 1201);
        verify(feedback, never()).recordSnapshot(eq("GW1"), anyInt(), eq("CONFIG"), any(), any());
    }
}
