package com.iot.platform.service.node;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.gateway.GatewayUplinkFeedbackService;
import org.junit.jupiter.api.Test;

import java.util.Date;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

public class NodeConfigResponseProtocolServiceTest {

    @Test
    public void recordsSnapshotAndMarksCommandFeedback() throws Exception {
        GatewayUplinkFeedbackService feedback = mock(GatewayUplinkFeedbackService.class);
        NodeConfigResponseProtocolService service = new NodeConfigResponseProtocolService(feedback);
        UplinkMessage message = message();

        service.process(message);

        JsonNode decoded = message.getServiceDataDecoded();
        verify(feedback).recordSnapshot(eq("GW1"), eq(14), eq("NODE_RESPONSE"), eq(decoded), any(Date.class));
        verify(feedback).markCommandFeedback("GW1", 14, decoded, 0);
    }

    private static UplinkMessage message() throws Exception {
        UplinkMessage message = new UplinkMessage();
        message.setGatewayId("GW1");
        message.setServiceType(14);
        message.setServiceDataDecoded(new ObjectMapper().readTree("{\"result\":0,\"message\":\"ok\"}"));
        return message;
    }
}
