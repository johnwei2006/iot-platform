package com.iot.platform.service.node;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.gateway.GatewayUplinkFeedbackService;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

public class SensorConfigResponseProtocolServiceTest {

    @Test
    public void onlyMarksCommandFeedback() throws Exception {
        GatewayUplinkFeedbackService feedback = mock(GatewayUplinkFeedbackService.class);
        SensorConfigResponseProtocolService service = new SensorConfigResponseProtocolService(feedback);
        UplinkMessage message = message();

        service.process(message);

        verify(feedback).markCommandFeedback("GW1", 18, message.getServiceDataDecoded(), 0);
        verify(feedback, never()).recordSnapshot(any(), anyInt(), any(), any(), any());
    }

    private static UplinkMessage message() throws Exception {
        UplinkMessage message = new UplinkMessage();
        message.setGatewayId("GW1");
        message.setServiceType(18);
        message.setServiceDataDecoded(new ObjectMapper().readTree("{\"result\":1,\"message\":\"fail\"}"));
        return message;
    }
}
