package com.iot.platform.service.node;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.model.SensorConfig;
import com.iot.platform.model.SensorMetadata;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.repository.sensor.SensorConfigRepository;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.converter.SensorMetadataRegistry;
import com.iot.platform.service.gateway.GatewayUplinkFeedbackService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class SensorConfigReportProtocolServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private SensorMetadataRegistry registry;
    private SensorConfigUplinkSupport support;
    private SensorConfigReportProtocolService service;

    @BeforeEach
    public void setUp() {
        registry = new SensorMetadataRegistry();
        support = new SensorConfigUplinkSupport(registry, null, null);
        SensorConfigUplinkPersistenceService persistence = mock(SensorConfigUplinkPersistenceService.class);
        when(persistence.apply(any(), any(), any(), any())).thenReturn(ProcessResult.success(0, 0));
        service = new SensorConfigReportProtocolService(support, persistence,
                mock(GatewayUplinkFeedbackService.class));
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

    @Test
    public void persistsSensorConfigIntoDedicatedTable() throws Exception {
        SensorConfigRepository repository = mock(SensorConfigRepository.class);
        SensorConfigUplinkPersistenceService persistence =
                new SensorConfigUplinkPersistenceService(repository);

        ProcessResult result = persistence.apply("GW1", "NODE1", mapper.readTree(
                "{\"nodeId\":\"NODE1\",\"result\":0,\"configTime\":{\"year\":26,\"month\":12,"
                        + "\"date\":21,\"hour\":10,\"minute\":30,\"second\":5},"
                        + "\"sensors\":[{\"channel\":3,\"sensorType\":2,\"sensorCode\":\"HUM01\","
                        + "\"readHex\":\"01030000\"}]}"), new Date());

        assertEquals(1, result.getProcessed());
        ArgumentCaptor<SensorConfig> captor = ArgumentCaptor.forClass(SensorConfig.class);
        verify(repository).save(captor.capture());
        SensorConfig saved = captor.getValue();
        assertEquals("GW1", saved.getGatewayCode());
        assertEquals("NODE1", saved.getNodeId());
        assertEquals(3, saved.getChannel().intValue());
        assertEquals("HUM01", saved.getSensorCode());
        assertEquals("01030000", saved.getReadHex());
        assertNotNull(saved.getConfigTime());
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
