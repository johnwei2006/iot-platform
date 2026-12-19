package com.iot.platform.service.downlink;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.iot.platform.codec.config.CodecProperties;
import com.iot.platform.codec.config.WorkerProperties;
import com.iot.platform.codec.mq.ConfirmMessagePublisher;
import com.iot.platform.codec.profile.DeviceProfileCache;
import com.iot.platform.codec.protocol.ProtocolRegistry;
import com.iot.platform.codec.protocol.ProtocolTestSupport;
import com.iot.platform.codec.service.DownlinkEncodeService;
import com.iot.platform.mq.DownlinkMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

public class DownlinkHandlersTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    public void validationAcceptsNonBlankDeviceId() {
        DownlinkMessage dm = message("D1");
        new DownlinkValidationHandler().handle(dm);
        assertEquals("D1", dm.getGatewayId());
    }

    @Test
    public void validationRejectsBlankDeviceId() {
        try {
            new DownlinkValidationHandler().handle(message("  "));
            fail("blank deviceId should be rejected");
        } catch (IllegalArgumentException e) {
            assertEquals("gatewayId is required for downlink", e.getMessage());
        }
    }

    @Test
    public void normalizationSetsEmptyPayloadWhenBothPayloadsMissing() {
        DownlinkMessage dm = message("D2");

        new DownlinkNormalizationHandler().handle(dm);

        assertEquals("", dm.getServiceData());
    }

    @Test
    public void normalizationKeepsBase64Payload() {
        DownlinkMessage dm = message("D3");
        dm.setServiceData("AQI=");

        new DownlinkNormalizationHandler().handle(dm);

        assertEquals("AQI=", dm.getServiceData());
    }

    @Test
    public void normalizationKeepsStructuredPayload() {
        DownlinkMessage dm = message("D4");
        ObjectNode decoded = mapper.createObjectNode();
        decoded.put("action", 9);
        dm.setServiceDataDecoded(decoded);

        new DownlinkNormalizationHandler().handle(dm);

        assertEquals(null, dm.getServiceData());
        assertEquals(9, dm.getServiceDataDecoded().path("action").asInt());
    }

    @Test
    public void publishEncodesLocallyAndSendsDirectlyToProxy() throws Exception {
        ConfirmMessagePublisher publisher = mock(ConfirmMessagePublisher.class);
        DownlinkMessage dm = message("D5");
        dm.setServiceType(99);
        dm.setServiceVersion(1);
        dm.setServiceDataEncoding(2);
        dm.setServiceDataProtocolVersion(1);
        ObjectNode decoded = mapper.createObjectNode();
        decoded.put("appType", 1);
        decoded.put("action", 2);
        dm.setServiceDataDecoded(decoded);

        new ProxyDownlinkPublisher(publisher, encodeService(), mapper, "iot.exchange", "proxy.downlink")
                .handle(dm);

        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(publisher).publish(eq("iot.exchange"), eq("proxy.downlink"), captor.capture());
        com.fasterxml.jackson.databind.JsonNode json = mapper.readTree(captor.getValue().getBody());
        assertEquals("D5", json.path("gatewayId").asText(), "wire key 已统一为 gatewayId");
        assertEquals(99, json.path("serviceType").asInt());
        assertEquals(false, json.has("serviceDataDecoded"), "发给 ProxyTcp 的报文不应带结构化字段");
        assertEquals(true, json.path("serviceData").asText().length() > 0, "serviceData 应已编码为二进制 base64");
        assertEquals(1, dm.getServiceDataDecoded().path("appType").asInt(), "入参不应被修改");
    }

    @Test
    public void publishFailureDeadLettersRawCommandAndPropagates() {
        ConfirmMessagePublisher publisher = mock(ConfirmMessagePublisher.class);
        doThrow(new RuntimeException("confirm timeout"))
                .when(publisher).publish(eq("iot.exchange"), eq("proxy.downlink"), any(Message.class));
        DownlinkMessage dm = message("D6");
        dm.setServiceType(99);

        try {
            new ProxyDownlinkPublisher(publisher, encodeService(), mapper, "iot.exchange", "proxy.downlink")
                    .handle(dm);
            fail("publish failure should propagate");
        } catch (ProxyDownlinkPublisher.DownlinkPublishException e) {
            assertEquals(true, e.getMessage().contains("confirm timeout"));
        }
        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(publisher).publish(eq("iot.dlx"), eq("iot.dlq"), captor.capture());
        String deadLettered = new String(captor.getValue().getBody(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(true, deadLettered.contains("\"D6\""), "DLQ 应保留原始指令");
    }

    @Test
    public void encodeFailureDeadLettersAndPropagates() {
        ConfirmMessagePublisher publisher = mock(ConfirmMessagePublisher.class);
        DownlinkMessage dm = message("D7");
        dm.setServiceType(0);

        try {
            new ProxyDownlinkPublisher(publisher, encodeService(), mapper, "iot.exchange", "proxy.downlink")
                    .handle(dm);
            fail("encode failure should propagate");
        } catch (ProxyDownlinkPublisher.DownlinkPublishException expected) {
            assertEquals(true, expected.getMessage().contains("serviceType"));
        }
        verify(publisher).publish(eq("iot.dlx"), eq("iot.dlq"), any(Message.class));
        verify(publisher, org.mockito.Mockito.times(1)).publish(any(String.class), any(String.class), any(Message.class));
    }

    @Test
    public void thirdPublisherSendsContractAndProxySkipsThirdTarget() throws Exception {
        ConfirmMessagePublisher publisher = mock(ConfirmMessagePublisher.class);
        DownlinkMessage dm = message("JSY_GW");
        dm.setTargetKind("THIRD_REST");
        dm.setVendorCode("JSY");
        dm.setGatewayCode("JSY_GW");
        dm.setNodeId("JSY_GW_K1");
        dm.setDeviceCode("c1");
        dm.setExternalDeviceId("E1");
        dm.setChannel(1);
        dm.setAction("ON");
        dm.setValue(1);
        dm.setEventId(12345);
        dm.setTimeoutSeconds(120);

        new ThirdDownlinkPublisher(publisher, mapper, "iot.exchange", "third.downlink").handle(dm);
        new ProxyDownlinkPublisher(publisher, encodeService(), mapper, "iot.exchange", "proxy.downlink").handle(dm);

        ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
        verify(publisher).publish(eq("iot.exchange"), eq("third.downlink"), captor.capture());
        com.fasterxml.jackson.databind.JsonNode json = mapper.readTree(captor.getValue().getBody());
        assertEquals("JSY", json.path("vendorCode").asText());
        assertEquals(12345, json.path("eventId").asInt());
        assertEquals("JSY_GW_K1", json.path("nodeCode").asText());
        assertEquals("E1", json.path("externalDeviceId").asText());
        assertEquals("ON", json.path("action").asText());
        verify(publisher, org.mockito.Mockito.times(1)).publish(any(String.class), any(String.class), any(Message.class));
    }

    @Test
    public void handlersAreNamedAndOrdered() {
        assertEquals("downlinkValidation", new DownlinkValidationHandler().name());
        assertEquals("downlinkNormalization", new DownlinkNormalizationHandler().name());
        assertEquals("downlinkPublish",
                new ProxyDownlinkPublisher(mock(ConfirmMessagePublisher.class), encodeService(), mapper, "e", "r").name());
        assertEquals("thirdDownlinkPublish",
                new ThirdDownlinkPublisher(mock(ConfirmMessagePublisher.class), mapper, "e", "r").name());
    }

    private DownlinkEncodeService encodeService() {
        try {
            ProtocolRegistry registry = new ProtocolRegistry();
            registry.init();
            return new DownlinkEncodeService(new DeviceProfileCache(new WorkerProperties()),
                    ProtocolTestSupport.manager(registry), new CodecProperties());
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private DownlinkMessage message(String deviceId) {
        DownlinkMessage dm = new DownlinkMessage();
        dm.setGatewayId(deviceId);
        return dm;
    }
}
