package com.iot.platform.service.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.upgrade.UpgradeRecordService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

public class GatewayUpgradeStatusProtocolServiceTest {

    @Test
    public void completedStatusMarksUpgradeCommandSuccessByEventId() throws Exception {
        GatewayUplinkFeedbackService feedbackService = mock(GatewayUplinkFeedbackService.class);
        GatewayUpgradeStatusProtocolService service =
                new GatewayUpgradeStatusProtocolService(feedbackService);

        UplinkMessage message = messageWith(8811, 5);

        ProcessResult result = service.process(message);

        assertEquals(ProcessResult.STATUS_OK, result.getStatus());
        JsonNode feedback = captureFeedback(feedbackService, 8811);
        assertEquals("SUCCESS", feedback.path("result").asText());
        assertEquals("FW-e2e-5B", feedback.path("upgradeId").asText());
        assertEquals(2, feedback.path("appType").asInt());
        assertEquals(5, feedback.path("status").asInt());
        assertEquals(100, feedback.path("percent").asInt());
        assertEquals("NODE0000001", feedback.path("nodeId").asText());
        assertTrue(feedback.path("message").asText().contains("status=5"));
    }

    @Test
    public void failedStatusMarksUpgradeCommandFailedByEventId() throws Exception {
        GatewayUplinkFeedbackService feedbackService = mock(GatewayUplinkFeedbackService.class);
        GatewayUpgradeStatusProtocolService service =
                new GatewayUpgradeStatusProtocolService(feedbackService);

        service.process(messageWith(8822, 6));

        JsonNode feedback = captureFeedback(feedbackService, 8822);
        assertEquals("FAIL", feedback.path("result").asText());
        assertEquals(6, feedback.path("status").asInt());
        assertTrue(feedback.path("message").asText().contains("status=6"));
    }

    @Test
    public void statusReportingAlsoRecordsUpgradeStep() throws Exception {
        GatewayUplinkFeedbackService feedbackService = mock(GatewayUplinkFeedbackService.class);
        UpgradeRecordService recordService = mock(UpgradeRecordService.class);
        GatewayUpgradeStatusProtocolService service =
                new GatewayUpgradeStatusProtocolService(feedbackService, recordService);

        service.process(messageWith(8833, 5));

        ArgumentCaptor<UplinkMessage> captured = ArgumentCaptor.forClass(UplinkMessage.class);
        verify(recordService).recordStatus(captured.capture());
        assertEquals(5, captured.getValue().getServiceDataDecoded().path("status").asInt());
        assertEquals("FW-e2e-5B", captured.getValue().getServiceDataDecoded().path("id").asText());
    }

    private static UplinkMessage messageWith(int eventId, int status) throws Exception {
        UplinkMessage message = new UplinkMessage();
        message.setGatewayId("GW1");
        message.setServiceType(92);
        message.setEventId(eventId);
        message.setMessageId(9999);
        JsonNode decoded = new ObjectMapper().readTree("{\"id\":\"FW-e2e-5B\",\"appType\":2,"
                + "\"status\":" + status + ",\"percent\":100,\"nodeId\":\"NODE0000001\"}");
        message.setServiceDataDecoded(decoded);
        return message;
    }

    private static JsonNode captureFeedback(GatewayUplinkFeedbackService feedbackService,
                                            int eventId) {
        ArgumentCaptor<JsonNode> feedback = ArgumentCaptor.forClass(JsonNode.class);
        verify(feedbackService).markCommandFeedback(eq("GW1"), eq(92), feedback.capture(), eq(eventId));
        return feedback.getValue();
    }
}
