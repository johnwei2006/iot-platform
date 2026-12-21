package com.iot.platform.service.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.converter.ProcessResult;
import org.junit.jupiter.api.Test;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

public class GatewayConfigReportProtocolServiceTest {

    @Test
    public void delegatesConfigApplyAndCmdFeedback() throws Exception {
        GatewayConfigService configService = mock(GatewayConfigService.class);
        GatewayUplinkFeedbackService feedback = mock(GatewayUplinkFeedbackService.class);
        GatewayConfigReportProtocolService service =
                new GatewayConfigReportProtocolService(configService, feedback);

        UplinkMessage message = new UplinkMessage();
        message.setGatewayId("GW1");
        message.setServiceType(8);
        message.setEventId(8801);
        JsonNode decoded = new ObjectMapper().readTree("{\"configVersion\":4}");
        message.setServiceDataDecoded(decoded);

        ProcessResult result = service.process(message);

        assertEquals(ProcessResult.STATUS_OK, result.getStatus());
        verify(configService).applyUpstream(eq("GW1"), eq(decoded), any(Date.class));
        verify(feedback, never()).recordSnapshot(any(), anyInt(), any(), any(), any());
        verify(feedback).markCommandFeedback("GW1", 8, decoded, 8801);
    }
}
