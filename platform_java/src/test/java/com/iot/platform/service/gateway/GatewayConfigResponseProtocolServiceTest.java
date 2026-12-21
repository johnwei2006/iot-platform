package com.iot.platform.service.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.mq.UplinkMessage;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

public class GatewayConfigResponseProtocolServiceTest {

    @Test
    public void onlyMarksCommandFeedback() throws Exception {
        GatewayUplinkFeedbackService feedback = mock(GatewayUplinkFeedbackService.class);
        GatewayConfigResponseProtocolService service = new GatewayConfigResponseProtocolService(feedback);
        UplinkMessage message = message(10, "{\"result\":0,\"message\":\"ok\"}");

        service.process(message);

        verify(feedback).markCommandFeedback("GW1", 10, message.getServiceDataDecoded(), 0);
        verify(feedback, never()).recordSnapshot(any(), anyInt(), any(), any(), any());
    }

    private static UplinkMessage message(int serviceType, String decoded) throws Exception {
        UplinkMessage message = new UplinkMessage();
        message.setGatewayId("GW1");
        message.setServiceType(serviceType);
        JsonNode node = new ObjectMapper().readTree(decoded);
        message.setServiceDataDecoded(node);
        return message;
    }
}
