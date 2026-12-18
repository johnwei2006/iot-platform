package com.iot.platform.service.node;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.LongNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.iot.platform.config.TdEngineProperties;
import com.iot.platform.model.Node;
import com.iot.platform.model.Sensor;
import com.iot.platform.model.SensorReading;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.repository.device.DeviceCtrlRepository;
import com.iot.platform.repository.node.NodeRepository;
import com.iot.platform.repository.sensor.SensorRepository;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.converter.SensorMetadataRegistry;
import com.iot.platform.service.gateway.GatewayUplinkFeedbackService;
import com.iot.platform.service.sensor.SensorService;
import com.iot.platform.timeseries.SensorReadingWriter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class SensorDataReportProtocolServiceTest {

    private final ObjectMapper mapper = new ObjectMapper();
    private SensorMetadataRegistry registry;
    private TdEngineProperties properties;
    private SensorReadingWriter writer;
    private GatewayUplinkFeedbackService feedbackService;
    private NodeService nodeService;
    private SensorService sensorService;
    private DeviceCtrlRepository deviceCtrlRepository;
    private SensorDataReportProtocolService service;

    @BeforeEach
    public void setUp() {
        registry = new SensorMetadataRegistry();
        registry.register("GW1", "NODE1", 1, "TEMP01", "1");
        properties = new TdEngineProperties();
        properties.getUnitBySensorType().put("1", "C");
        writer = mock(SensorReadingWriter.class);
        when(writer.write(any())).thenAnswer(inv -> ((List<?>) inv.getArgument(0)).size());
        feedbackService = mock(GatewayUplinkFeedbackService.class);
        nodeService = mock(NodeService.class);
        sensorService = mock(SensorService.class);
        deviceCtrlRepository = mock(DeviceCtrlRepository.class);
        service = new SensorDataReportProtocolService(registry, properties, writer, null, null,
                feedbackService, nodeService, sensorService, deviceCtrlRepository);
    }

    @Test
    public void usesSensorDataReportServiceType() {
        assertEquals(0x18, service.serviceType().getCode());
    }

    @Test
    public void convertsMultipleChannelsAndFiltersInvalidReadings() throws Exception {
        long expectedTs = LocalDateTime.of(2026, 11, 12, 10, 20, 30)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        UplinkMessage up = message(
                "{\"nodeId\":\"NODE1\",\"collectTime\":{\"year\":26,\"month\":11,\"date\":12,"
                        + "\"hour\":10,\"minute\":20,\"second\":30},"
                        + "\"collectResponse\":0,\"sensorSize\":3,\"sensors\":["
                        + "{\"channel\":1,\"channelResult\":0,\"sensorValue\":235},"
                        + "{\"channel\":2,\"channelResult\":1,\"sensorValue\":999},"
                        + "{\"channel\":3,\"channelResult\":0,\"sensorValue\":42}]}");

        ProcessResult result = service.process(up);

        assertEquals(ProcessResult.STATUS_OK, result.getStatus());
        assertEquals(2, result.getProcessed());
        assertEquals(1, result.getSkipped());

        List<SensorReading> readings = capturedReadings();
        assertEquals(2, readings.size());
        SensorReading first = readings.get(0);
        assertEquals(expectedTs, first.getTs());
        assertEquals("1", first.getSensortype());
        assertEquals("GW1", first.getStationcode());
        assertEquals("NODE1", first.getNodecode());
        assertEquals("TEMP01", first.getSensorcode());
        assertEquals("C", first.getUnit());
        assertEquals(235.0, first.getSenval(), 0.0001);

        SensorReading fallback = readings.get(1);
        assertEquals("CH3", fallback.getSensorcode());
        assertEquals("", fallback.getSensortype());
        assertEquals("", fallback.getUnit());
        assertEquals(42.0, fallback.getSenval(), 0.0001);
        assertEquals(1, registry.size());
    }

    @Test
    public void fallsBackToMessageTimestampWhenCollectTimeMissing() throws Exception {
        UplinkMessage up = message(
                "{\"nodeId\":\"NODE1\",\"sensors\":[{\"channel\":1,"
                        + "\"channelResult\":0,\"sensorValue\":1}]}");
        up.setTimestamp(1700000000L);

        service.process(up);

        assertEquals(1700000000000L, capturedReadings().get(0).getTs());
    }

    @Test
    public void fallsBackToCurrentTimeWhenNoTimestamp() throws Exception {
        UplinkMessage up = message(
                "{\"nodeId\":\"NODE1\",\"sensors\":[{\"channel\":1,"
                        + "\"channelResult\":0,\"sensorValue\":1}]}");
        long before = System.currentTimeMillis();

        service.process(up);

        long ts = capturedReadings().get(0).getTs();
        assertTrue(ts >= before);
        assertTrue(ts <= System.currentTimeMillis() + 1000);
    }

    @Test
    public void resolvesTime6ObjectHexAndEpochForms() throws Exception {
        long expected = LocalDateTime.of(2026, 11, 12, 10, 20, 30)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();

        assertEquals(expected, SensorDataReportProtocolService.resolveTimestamp(
                mapper.readTree("{\"year\":26,\"month\":11,\"date\":12,"
                        + "\"hour\":10,\"minute\":20,\"second\":30}"), 111L));
        assertEquals(expected, SensorDataReportProtocolService.resolveTimestamp(
                new TextNode("1a0b0c0a141e"), 111L));
        assertEquals(1700000000000L, SensorDataReportProtocolService.resolveTimestamp(
                new LongNode(1700000000L), 111L));
        assertEquals(111L, SensorDataReportProtocolService.resolveTimestamp(
                mapper.readTree("{\"year\":-1}"), 111L));
        assertEquals(111L, SensorDataReportProtocolService.resolveTimestamp(null, 111L));
        assertEquals(2000000000000L, SensorDataReportProtocolService.normalizeEpoch(2000000000000L));
        assertEquals(0L, SensorDataReportProtocolService.normalizeEpoch(0L));
    }

    @Test
    public void skipsMessageWithoutSensorsArray() throws Exception {
        ProcessResult result = service.process(message("{\"nodeId\":\"NODE1\"}"));
        assertEquals(0, result.getProcessed());
        assertEquals(1, result.getSkipped());
        verify(writer, never()).write(any());
    }

    @Test
    public void writerReturningZeroDoesNotFailConversion() throws Exception {
        doReturn(0).when(writer).write(any());
        UplinkMessage up = message(
                "{\"nodeId\":\"NODE1\",\"sensors\":[{\"channel\":1,"
                        + "\"channelResult\":0,\"sensorValue\":1}]}");

        ProcessResult result = service.process(up);

        assertEquals(ProcessResult.STATUS_OK, result.getStatus());
        assertEquals(1, result.getProcessed());
    }

    @Test
    public void closesSensorUploadNoticeByEventId() throws Exception {
        UplinkMessage up = message("{\"nodeId\":\"NODE1\",\"collectResponse\":0,\"sensorSize\":1,"
                + "\"sensors\":[{\"channel\":1,\"channelResult\":0,\"sensorValue\":235}]}");
        up.setEventId(1234567);

        service.process(up);

        ArgumentCaptor<JsonNode> feedback = ArgumentCaptor.forClass(JsonNode.class);
        verify(feedbackService).markCommandFeedback(eq("GW1"), eq(0x18),
                feedback.capture(), eq(1234567));
        assertEquals("SUCCESS", feedback.getValue().path("result").asText());
        assertEquals("sensor data report success", feedback.getValue().path("message").asText());
    }

    @Test
    public void failedCollectResponseMarksSensorUploadNoticeFailed() throws Exception {
        UplinkMessage up = message("{\"nodeId\":\"NODE1\",\"collectResponse\":2,\"sensorSize\":1,"
                + "\"sensors\":[{\"channel\":1,\"channelResult\":0,\"sensorValue\":235}]}");
        up.setEventId(7654321);

        service.process(up);

        ArgumentCaptor<JsonNode> feedback = ArgumentCaptor.forClass(JsonNode.class);
        verify(feedbackService).markCommandFeedback(eq("GW1"), eq(0x18),
                feedback.capture(), eq(7654321));
        assertEquals("FAIL", feedback.getValue().path("result").asText());
        assertEquals("sensor data report failed: 2", feedback.getValue().path("message").asText());
    }

    @Test
    public void resolvesMetadataFromDatabaseWhenRegistryMisses() throws Exception {
        SensorMetadataRegistry emptyRegistry = new SensorMetadataRegistry();
        NodeRepository nodeRepository = mock(NodeRepository.class);
        SensorRepository sensorRepository = mock(SensorRepository.class);
        Node node = new Node();
        node.setNodeCode("NODE1");
        node.setGatewayCode("GW1");
        when(nodeRepository.findByNodeCode("NODE1")).thenReturn(Optional.of(node));
        Sensor sensor = new Sensor();
        sensor.setChannel("1");
        sensor.setSensorCode("DB_TEMP");
        sensor.setSensorClassType("2");
        when(sensorRepository.findByNodeCode("NODE1")).thenReturn(Collections.singletonList(sensor));
        properties.getUnitBySensorType().put("2", "K");
        service = new SensorDataReportProtocolService(
                emptyRegistry, properties, writer, sensorRepository, nodeRepository, feedbackService,
                nodeService, sensorService, deviceCtrlRepository);

        service.process(message("{\"nodeId\":\"NODE1\",\"sensors\":[{\"channel\":1,"
                + "\"channelResult\":0,\"sensorValue\":1}]}"));

        SensorReading reading = capturedReadings().get(0);
        assertEquals("DB_TEMP", reading.getSensorcode());
        assertEquals("2", reading.getSensortype());
        assertEquals("K", reading.getUnit());
        assertEquals(1, emptyRegistry.size());
    }

    @Test
    public void marksNodeDeviceCtrlAndRealSensorOnlineOnReport() throws Exception {
        UplinkMessage up = message(
                "{\"nodeId\":\"NODE1\",\"collectResponse\":0,\"sensorSize\":2,\"sensors\":["
                        + "{\"channel\":1,\"channelResult\":0,\"sensorValue\":235},"
                        + "{\"channel\":3,\"channelResult\":0,\"sensorValue\":42}]}");

        service.process(up);

        verify(nodeService).markReport("NODE1", 1, null, null, null, null, null);
        verify(deviceCtrlRepository).markOnlineByNodeCode("NODE1");
        verify(sensorService).markReport("TEMP01", null);
        verify(sensorService, never()).markReport(eq("CH3"), any());
    }

    @Test
    public void marksNodeOnlineEvenWhenSensorsArrayMissing() throws Exception {
        service.process(message("{\"nodeId\":\"NODE1\"}"));

        verify(nodeService).markReport("NODE1", 1, null, null, null, null, null);
        verify(deviceCtrlRepository).markOnlineByNodeCode("NODE1");
        verify(sensorService, never()).markReport(any(), any());
        verify(writer, never()).write(any());
    }

    @Test
    public void toleratesNullStateServices() throws Exception {
        service = new SensorDataReportProtocolService(registry, properties, writer, null, null,
                feedbackService, null, null, null);

        ProcessResult result = service.process(message(
                "{\"nodeId\":\"NODE1\",\"sensors\":[{\"channel\":1,"
                        + "\"channelResult\":0,\"sensorValue\":1}]}"));

        assertEquals(ProcessResult.STATUS_OK, result.getStatus());
        assertEquals(1, result.getProcessed());
    }

    @SuppressWarnings("unchecked")
    private List<SensorReading> capturedReadings() {
        ArgumentCaptor<List<SensorReading>> captor =
                (ArgumentCaptor<List<SensorReading>>) (ArgumentCaptor<?>) ArgumentCaptor.forClass(List.class);
        verify(writer).write(captor.capture());
        return captor.getValue();
    }

    private UplinkMessage message(String decodedJson) throws Exception {
        UplinkMessage up = new UplinkMessage();
        up.setGatewayId("GW1");
        up.setServiceType(0x18);
        up.setDecodeStatus("OK");
        up.setServiceDataDecoded(mapper.readTree(decodedJson));
        return up;
    }
}
