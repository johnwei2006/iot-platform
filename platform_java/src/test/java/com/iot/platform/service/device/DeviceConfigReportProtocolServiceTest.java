package com.iot.platform.service.device;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.model.DeviceConfig;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.repository.device.DeviceConfigRepository;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.gateway.GatewayUplinkFeedbackService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

public class DeviceConfigReportProtocolServiceTest {

    @Test
    public void appliesDeviceConfigToDedicatedTable() throws Exception {
        DeviceConfigRepository repository = mock(DeviceConfigRepository.class);
        DeviceConfigUplinkPersistenceService persistence = new DeviceConfigUplinkPersistenceService(repository);
        GatewayUplinkFeedbackService feedback = mock(GatewayUplinkFeedbackService.class);
        DeviceConfigReportProtocolService service =
                new DeviceConfigReportProtocolService(feedback, persistence);

        UplinkMessage message = new UplinkMessage();
        message.setGatewayId("GW1");
        message.setServiceType(20);
        message.setEventId(2001);
        JsonNode decoded = new ObjectMapper().readTree(
                "{\"nodeId\":\"NODE1\",\"result\":0,\"deviceSize\":1,\"devices\":["
                        + "{\"channel\":5,\"switchType\":1,\"deviceType\":7,\"deviceCode\":\"DEV05\","
                        + "\"onHex\":\"0105\",\"offHex\":\"0205\",\"setHex\":\"0305\"}],"
                        + "\"configTime\":{\"year\":26,\"month\":12,\"date\":21,"
                        + "\"hour\":11,\"minute\":12,\"second\":13}}");
        message.setServiceDataDecoded(decoded);

        ProcessResult result = service.process(message);

        assertEquals(1, result.getProcessed());
        ArgumentCaptor<DeviceConfig> captor = ArgumentCaptor.forClass(DeviceConfig.class);
        verify(repository).save(captor.capture());
        DeviceConfig saved = captor.getValue();
        assertEquals("GW1", saved.getGatewayCode());
        assertEquals("NODE1", saved.getNodeId());
        assertEquals(5, saved.getChannel().intValue());
        assertEquals("DEV05", saved.getDeviceCode());
        assertEquals(1, saved.getSwitchType().intValue());
        assertEquals(7, saved.getDeviceType().intValue());
        assertEquals("0105", saved.getOnHex());
        assertEquals("0205", saved.getOffHex());
        assertEquals("0305", saved.getSetHex());
        verify(feedback).recordSnapshot(eq("GW1"), eq(20), eq("DEVICE"), eq(decoded), any(Date.class));
        verify(feedback).markCommandFeedback("GW1", 20, decoded, 2001);
    }
}
