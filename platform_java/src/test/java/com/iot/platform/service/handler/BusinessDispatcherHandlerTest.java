package com.iot.platform.service.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.service.converter.ProcessResult;
import com.iot.platform.service.protocol.AbstractUplinkProtocolService;
import com.iot.platform.service.protocol.UplinkProtocolService;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class BusinessDispatcherHandlerTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    public void dispatchesOnlyToMatchingProtocolService() throws Exception {
        UplinkProtocolService sensor = mock(UplinkProtocolService.class);
        UplinkProtocolService other = mock(UplinkProtocolService.class);
        when(sensor.serviceType()).thenReturn(ServiceType.GATEWAY_SENSOR_DATA_REPORT);
        when(other.serviceType()).thenReturn(ServiceType.GATEWAY_CONFIG_SENSOR_REPORT);
        when(sensor.process(any(UplinkMessage.class)))
                .thenReturn(ProcessResult.success(2, 1));

        BusinessDispatcherHandler handler =
                new BusinessDispatcherHandler(Arrays.asList(sensor, other));
        ProcessResult result = handler.dispatch(message(24, "{\"sensors\":[]}", "OK"));

        assertTrue(result.isHandled());
        assertEquals(ProcessResult.STATUS_OK, result.getStatus());
        assertEquals(2, result.getProcessed());
        assertEquals(1, result.getSkipped());
        verify(sensor).process(any(UplinkMessage.class));
        verify(other, never()).process(any(UplinkMessage.class));
    }

    @Test
    public void returnsFailureWhenServiceThrows() throws Exception {
        UplinkProtocolService service = mock(UplinkProtocolService.class);
        when(service.serviceType()).thenReturn(ServiceType.GATEWAY_SENSOR_DATA_REPORT);
        when(service.process(any(UplinkMessage.class)))
                .thenThrow(new RuntimeException("boom"));

        BusinessDispatcherHandler handler =
                new BusinessDispatcherHandler(Collections.singletonList(service));
        ProcessResult result = handler.dispatch(message(24, "{\"sensors\":[]}", "OK"));

        assertEquals(ProcessResult.STATUS_ERROR, result.getStatus());
        verify(service).process(any(UplinkMessage.class));
    }

    @Test
    public void skipsMessagesWithBadDecodeStatus() throws Exception {
        UplinkProtocolService service = mock(UplinkProtocolService.class);
        when(service.serviceType()).thenReturn(ServiceType.GATEWAY_SENSOR_DATA_REPORT);
        BusinessDispatcherHandler handler =
                new BusinessDispatcherHandler(Collections.singletonList(service));

        ProcessResult failed = handler.dispatch(message(24, "{\"sensors\":[]}", "FAILED"));
        assertEquals(ProcessResult.STATUS_SKIPPED, failed.getStatus());
        assertFalse(failed.isHandled());
        verify(service, never()).process(any(UplinkMessage.class));
    }

    @Test
    public void dispatchesEmptyPayloadProtocolWithoutDecodedFields() throws Exception {
        UplinkProtocolService service = mock(UplinkProtocolService.class);
        when(service.serviceType()).thenReturn(ServiceType.GATEWAY_HEART_BEAT);
        when(service.process(any(UplinkMessage.class)))
                .thenReturn(ProcessResult.success(0, 0));
        BusinessDispatcherHandler handler =
                new BusinessDispatcherHandler(Collections.singletonList(service));

        ProcessResult result = handler.dispatch(message(1, null, "OK"));

        assertEquals(ProcessResult.STATUS_OK, result.getStatus());
        verify(service).process(any(UplinkMessage.class));
    }

    @Test
    public void dispatchesEmptyDecodeStatusForEmptyPayloadProtocols() throws Exception {
        // 0x01/0x04 等空报文上行解码成功但 decodeStatus=EMPTY，必须同样进入业务分派
        UplinkProtocolService service = mock(UplinkProtocolService.class);
        when(service.serviceType()).thenReturn(ServiceType.GATEWAY_TIME_SYNC_REQUEST);
        when(service.process(any(UplinkMessage.class)))
                .thenReturn(ProcessResult.success(1, 0));
        BusinessDispatcherHandler handler =
                new BusinessDispatcherHandler(Collections.singletonList(service));

        ProcessResult result = handler.dispatch(message(4, null, "EMPTY"));

        assertEquals(ProcessResult.STATUS_OK, result.getStatus());
        verify(service).process(any(UplinkMessage.class));
    }

    @Test
    public void returnsNoServiceWhenNothingRegistered() throws Exception {
        BusinessDispatcherHandler handler = new BusinessDispatcherHandler(
                Collections.<UplinkProtocolService>emptyList());
        ProcessResult result = handler.dispatch(message(24, "{\"sensors\":[]}", "OK"));
        assertEquals(ProcessResult.STATUS_NO_SERVICE, result.getStatus());
        assertFalse(result.isHandled());
    }

    @Test
    public void allowsLegacyMessagesWithoutDecodeStatus() throws Exception {
        UplinkProtocolService service = mock(UplinkProtocolService.class);
        when(service.serviceType()).thenReturn(ServiceType.GATEWAY_SENSOR_DATA_REPORT);
        when(service.process(any(UplinkMessage.class)))
                .thenReturn(ProcessResult.success(1, 0));

        BusinessDispatcherHandler handler =
                new BusinessDispatcherHandler(Collections.singletonList(service));
        ProcessResult result = handler.dispatch(message(24, "{\"a\":1}", null));
        assertEquals(ProcessResult.STATUS_OK, result.getStatus());
    }

    @Test
    public void rejectsDuplicateServiceTypes() {
        UplinkProtocolService first = mock(UplinkProtocolService.class);
        UplinkProtocolService second = mock(UplinkProtocolService.class);
        when(first.serviceType()).thenReturn(ServiceType.GATEWAY_SENSOR_DATA_REPORT);
        when(second.serviceType()).thenReturn(ServiceType.GATEWAY_SENSOR_DATA_REPORT);

        assertThrows(IllegalStateException.class,
                () -> new BusinessDispatcherHandler(Arrays.asList(first, second)));
    }

    @Test
    public void dispatchesRealTemplateServiceWithoutChangingResult() throws Exception {
        UplinkProtocolService service = new AbstractUplinkProtocolService(ServiceType.GATEWAY_HEART_BEAT) {
            @Override
            protected ProcessResult doProcess(UplinkMessage message) {
                return ProcessResult.success(0, 0);
            }
        };
        BusinessDispatcherHandler handler =
                new BusinessDispatcherHandler(Collections.singletonList(service));

        ProcessResult result = handler.dispatch(message(1, null, "OK"));

        assertEquals(ProcessResult.STATUS_OK, result.getStatus());
        assertEquals(0, result.getProcessed());
    }

    private UplinkMessage message(int serviceType, String decodedJson, String decodeStatus)
            throws Exception {
        UplinkMessage up = new UplinkMessage();
        up.setGatewayId("GW1");
        up.setServiceType(serviceType);
        up.setDecodeStatus(decodeStatus);
        if (decodedJson != null) {
            up.setServiceDataDecoded(mapper.readTree(decodedJson));
        }
        return up;
    }
}
