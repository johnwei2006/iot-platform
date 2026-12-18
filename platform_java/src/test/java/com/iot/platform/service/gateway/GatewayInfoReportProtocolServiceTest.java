package com.iot.platform.service.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.model.GatewayInfoHistory;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.repository.gateway.GatewayInfoHistoryRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class GatewayInfoReportProtocolServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    public void persistsInfoHistoryAndRecordsSnapshot() throws Exception {
        GatewayInfoHistoryRepository historyRepository = mock(GatewayInfoHistoryRepository.class);
        when(historyRepository.save(any(GatewayInfoHistory.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        GatewayUplinkFeedbackService feedback = mock(GatewayUplinkFeedbackService.class);
        GatewayInfoReportProtocolService service =
                new GatewayInfoReportProtocolService(historyRepository, feedback);

        UplinkMessage message = new UplinkMessage();
        message.setGatewayId("GW1");
        message.setServiceType(6);
        message.setEventId(6601);
        message.setTimestamp(1_700_000_000_000L);
        JsonNode decoded = mapper.readTree("{\"configVersion\":3,\"gatewayId\":\"GW-009\","
                + "\"heartbeatInterval\":60,\"firmwareVersion\":\"010203\",\"adapterExists\":1,"
                + "\"rtcTime\":{\"hex\":\"1a0102030405\",\"year\":26,\"month\":1,\"date\":2,"
                + "\"hour\":3,\"minute\":4,\"second\":5},"
                + "\"latestRebootTime\":{\"hex\":\"1a0b1e0b270a\",\"year\":26,\"month\":11,\"date\":30,"
                + "\"hour\":11,\"minute\":39,\"second\":10}}");
        message.setServiceDataDecoded(decoded);

        service.process(message);

        ArgumentCaptor<GatewayInfoHistory> captor = ArgumentCaptor.forClass(GatewayInfoHistory.class);
        verify(historyRepository).save(captor.capture());
        GatewayInfoHistory saved = captor.getValue();
        assertEquals("GW1", saved.getGatewayCode());
        assertEquals(Integer.valueOf(3), saved.getConfigVersion());
        assertEquals("GW-009", saved.getGatewayId());
        assertEquals(Integer.valueOf(60), saved.getHeartbeatInterval());
        assertEquals("010203", saved.getFirmwareVersion());
        assertEquals(Integer.valueOf(1), saved.getAdapterExists());
        assertEquals("2026-01-02 03:04:05", saved.getRtcTime());
        assertEquals("2026-11-30 11:39:10", saved.getLatestRebootTime());
        assertEquals(19, saved.getRtcTime().length());
        assertEquals(19, saved.getLatestRebootTime().length());
        assertEquals(new Date(1_700_000_000_000L), saved.getReportedAt());
        verify(feedback).recordSnapshot(eq("GW1"), eq(6), eq("INFO"), eq(decoded), any(Date.class));
        verify(feedback).markCommandFeedback(eq("GW1"), eq(6), eq(decoded), eq(6601));
    }

    @Test
    public void keepsUsableTime6TextWhenComponentFieldsAreMissing() throws Exception {
        GatewayInfoHistory dst = new GatewayInfoHistory();
        JsonNode decoded = mapper.readTree("{\"rtcTime\":{\"hex\":\"1a0102030405\"},"
                + "\"latestRebootTime\":\"2026-01-02 03:04:05\"}");

        GatewayUplinkFeedbackService.applyInfoFields(decoded, dst);

        assertEquals("1a0102030405", dst.getRtcTime());
        assertEquals("2026-01-02 03:04:05", dst.getLatestRebootTime());
    }
}
