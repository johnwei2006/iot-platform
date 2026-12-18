package com.iot.platform.service.node;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.model.SensorMetadata;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.converter.SensorMetadataRegistry;
import com.iot.platform.service.gateway.GatewayUplinkFeedbackService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;

public class SensorConfigReportProtocolServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private SensorMetadataRegistry registry;
    private SensorConfigUplinkSupport support;
    private SensorConfigReportProtocolService service;

    @BeforeEach
    public void setUp() {
        registry = new SensorMetadataRegistry();
        support = new SensorConfigUplinkSupport(registry, null, null);
        service = new SensorConfigReportProtocolService(support, mock(GatewayUplinkFeedbackService.class));
    }

    @Test
    public void usesConfigReportServiceType() {
        assertEquals(0x10, service.serviceType().getCode());
    }

    @Test
    public void registersSensorMetadataFromConfigReport() throws Exception {
        UplinkMessage up = message(
                "{\"nodeId\":\"NODE1\",\"sensorSize\":2,\"sensors\":["
                        + "{\"channel\":1,\"sensorType\":1,\"sensorCode\":\"TEMP01\"},"
                        + "{\"channel\":2,\"sensorType\":2,\"sensorCode\":\"HUM01\"}]}");

        ProcessResult result = service.process(up);

        assertEquals(2, result.getProcessed());
        assertEquals(0, result.getSkipped());
        SensorMetadata first = registry.lookup("GW1", "NODE1", 1);
        assertNotNull(first);
        assertEquals("TEMP01", first.getSensorCode());
        assertEquals("1", first.getSensorType());
        assertEquals("HUM01", registry.lookup("GW1", "NODE1", 2).getSensorCode());
        assertEquals(2, registry.size());
    }

    @Test
    public void downlinkConfigRegistrationOverwritesSameKey() throws Exception {
        support.apply("GW1", null, mapper.readTree(
                "{\"nodeId\":\"NODE1\",\"sensors\":[{\"channel\":1,"
                        + "\"sensorType\":1,\"sensorCode\":\"OLD\"}]}"));
        support.apply("GW1", null, mapper.readTree(
                "{\"nodeId\":\"NODE1\",\"sensors\":[{\"channel\":1,"
                        + "\"sensorType\":3,\"sensorCode\":\"NEW\"}]}"));

        assertEquals(1, registry.size());
        SensorMetadata meta = registry.lookup("GW1", "NODE1", 1);
        assertEquals("NEW", meta.getSensorCode());
        assertEquals("3", meta.getSensorType());
        assertFalse(meta.isFallback());
    }

    @Test
    public void fallsBackToEnvelopeNodeIdWhenDecodedAbsent() throws Exception {
        UplinkMessage up = message(
                "{\"sensors\":[{\"channel\":1,\"sensorType\":1,\"sensorCode\":\"TEMP01\"}]}");
        up.setNodeId("ENV_NODE");

        service.process(up);

        assertNotNull(registry.lookup("GW1", "ENV_NODE", 1));
        assertEquals("TEMP01", registry.lookup("GW1", "ENV_NODE", 1).getSensorCode());
    }

    @Test
    public void skipsMalformedConfigEntries() throws Exception {
        ProcessResult missing = service.process(message("{\"result\":0}"));
        assertEquals(0, missing.getProcessed());
        assertEquals(1, missing.getSkipped());

        ProcessResult partial = service.process(message(
                "{\"nodeId\":\"NODE1\",\"sensors\":["
                        + "{\"sensorType\":1,\"sensorCode\":\"NO_CHANNEL\"},"
                        + "{\"channel\":7,\"sensorType\":1}]}"));
        assertEquals(1, partial.getProcessed());
        assertEquals(1, partial.getSkipped());
        assertEquals("CH7", registry.lookup("GW1", "NODE1", 7).getSensorCode());
    }

    private UplinkMessage message(String decodedJson) throws Exception {
        UplinkMessage up = new UplinkMessage();
        up.setGatewayId("GW1");
        up.setServiceType(0x10);
        up.setDecodeStatus("OK");
        up.setServiceDataDecoded(mapper.readTree(decodedJson));
        return up;
    }
}
