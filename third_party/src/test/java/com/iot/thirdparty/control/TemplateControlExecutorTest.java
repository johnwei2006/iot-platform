package com.iot.thirdparty.control;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.thirdparty.model.ThirdControlMapping;
import com.iot.thirdparty.model.ThirdDeviceMapping;
import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.mq.ThirdDownlinkMessage;
import com.iot.thirdparty.rest.VendorRestClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class TemplateControlExecutorTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Mock
    private VendorRestClient client;

    private ThirdControlMapping mapping(String condition) {
        ThirdControlMapping mapping = new ThirdControlMapping();
        mapping.setHttpPath("/control/on");
        mapping.setBodyTemplate("{\"deviceCode\":\"{externalId}\",\"value\":{value}}");
        mapping.setSuccessCondition(condition);
        mapping.setFeedbackMode(ThirdControlMapping.MODE_SYNC);
        return mapping;
    }

    @Test
    public void rendersBodyAndMatchesSuccessCondition() throws Exception {
        JsonNode response = mapper.readTree("{\"code\":200,\"result\":{\"ok\":true}}");
        ThirdEndpoint endpoint = endpoint();
        when(client.postRaw(eq(endpoint), eq("/control/on"), anyString())).thenReturn(response);

        ControlExecutionResult result = new TemplateControlExecutor(client, new TemplateRenderer())
                .execute(endpoint, device(), mapping("code=200,result.ok=true"), message());

        assertTrue(result.isSuccess());
        assertTrue(result.getRequestBody().contains("\"deviceCode\":\"E1\""));
        assertTrue(result.getRequestBody().contains("\"value\":1"));
        assertEquals(ThirdControlMapping.MODE_SYNC, result.getFeedbackMode());
    }

    @Test
    public void failedConditionIsReportedAsFailure() throws Exception {
        ThirdEndpoint endpoint = endpoint();
        when(client.postRaw(eq(endpoint), eq("/control/on"), anyString()))
                .thenReturn(mapper.readTree("{\"code\":500}"));

        ControlExecutionResult result = new TemplateControlExecutor(client, new TemplateRenderer())
                .execute(endpoint, device(), mapping("code=200"), message());

        assertFalse(result.isSuccess());
    }

    private ThirdEndpoint endpoint() {
        ThirdEndpoint endpoint = new ThirdEndpoint();
        endpoint.setId("e1");
        endpoint.setVendorCode("JSY");
        return endpoint;
    }

    private ThirdDeviceMapping device() {
        ThirdDeviceMapping device = new ThirdDeviceMapping();
        device.setExternalDeviceId("E1");
        return device;
    }

    private ThirdDownlinkMessage message() {
        ThirdDownlinkMessage message = new ThirdDownlinkMessage();
        message.setVendorCode("JSY");
        message.setExternalDeviceId("E1");
        message.setChannel(1);
        message.setAction("ON");
        message.setValue(1);
        return message;
    }
}
