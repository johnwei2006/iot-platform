package com.iot.thirdparty.control;

import com.iot.thirdparty.mapper.ThirdControlMappingMapper;
import com.iot.thirdparty.mapper.ThirdDeviceMappingMapper;
import com.iot.thirdparty.mapper.ThirdEndpointMapper;
import com.iot.thirdparty.model.ThirdControlMapping;
import com.iot.thirdparty.model.ThirdDeviceMapping;
import com.iot.thirdparty.model.ThirdEndpoint;
import com.iot.thirdparty.mq.ThirdDownlinkMessage;
import com.iot.thirdparty.persist.RawLogWriter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class ControlExecutionServiceTest {

    @Mock
    private ThirdEndpointMapper endpointMapper;
    @Mock
    private ThirdDeviceMappingMapper deviceMappingMapper;
    @Mock
    private ThirdControlMappingMapper controlMappingMapper;
    @Mock
    private TemplateControlExecutor executor;
    @Mock
    private FeedbackCorrelationStore feedbackStore;
    @Mock
    private ControlFeedbackPublisher feedbackPublisher;
    @Mock
    private RawLogWriter rawLogWriter;

    private ControlExecutionService service;

    @BeforeEach
    public void setUp() {
        service = new ControlExecutionService(endpointMapper, deviceMappingMapper, controlMappingMapper,
                List.of(), executor, feedbackStore, feedbackPublisher, rawLogWriter);
    }

    @Test
    public void syncModePublishesFeedbackImmediately() {
        when(endpointMapper.selectOne(any())).thenReturn(endpoint());
        when(deviceMappingMapper.selectOne(any())).thenReturn(device());
        when(controlMappingMapper.selectOne(any())).thenReturn(mapping());
        when(executor.execute(any(), any(), any(), any())).thenReturn(
                new ControlExecutionResult(true, "{}", "{\"code\":200}", ThirdControlMapping.MODE_SYNC));

        service.execute(message());

        verify(feedbackPublisher).publish(any(FeedbackCorrelationStore.Pending.class), eq(true), anyString());
        verify(feedbackStore, never()).register(any());
        verify(rawLogWriter).write(eq("JSY"), eq("JSY_GW"), eq("OUT"), eq("/control"),
                any(byte[].class), eq("OK"), anyString());
    }

    @Test
    public void callbackModeRegistersPendingFeedback() {
        when(endpointMapper.selectOne(any())).thenReturn(endpoint());
        when(deviceMappingMapper.selectOne(any())).thenReturn(device());
        when(controlMappingMapper.selectOne(any())).thenReturn(mapping());
        when(executor.execute(any(), any(), any(), any())).thenReturn(new ControlExecutionResult(true,
                "{}", "{\"code\":200}", ThirdControlMapping.MODE_CALLBACK));

        service.execute(message());

        verify(feedbackStore).register(any(FeedbackCorrelationStore.Pending.class));
        verify(feedbackPublisher, never()).publish(any(FeedbackCorrelationStore.Pending.class),
                anyBoolean(), anyString());
    }

    private ThirdEndpoint endpoint() {
        ThirdEndpoint endpoint = new ThirdEndpoint();
        endpoint.setId("e1");
        endpoint.setVendorCode("JSY");
        endpoint.setGatewayCode("JSY_GW");
        return endpoint;
    }

    private ThirdDeviceMapping device() {
        ThirdDeviceMapping device = new ThirdDeviceMapping();
        device.setVendorCode("JSY");
        device.setExternalDeviceId("E1");
        device.setGatewayCode("JSY_GW");
        device.setDeviceCategory("VALVE");
        device.setCollectNodeCode("JSY_GW_C1");
        device.setControlNodeCode("JSY_GW_K1");
        return device;
    }

    private ThirdControlMapping mapping() {
        ThirdControlMapping mapping = new ThirdControlMapping();
        mapping.setVendorCode("JSY");
        mapping.setDeviceCategory("VALVE");
        mapping.setAction("ON");
        mapping.setHttpPath("/control");
        mapping.setBodyTemplate("{}");
        mapping.setFeedbackMode(ThirdControlMapping.MODE_SYNC);
        return mapping;
    }

    private ThirdDownlinkMessage message() {
        ThirdDownlinkMessage message = new ThirdDownlinkMessage();
        message.setVendorCode("JSY");
        message.setEventId(123);
        message.setGatewayCode("JSY_GW");
        message.setNodeCode("JSY_GW_K1");
        message.setDeviceCode("c1");
        message.setExternalDeviceId("E1");
        message.setChannel(1);
        message.setAction("ON");
        message.setValue(1);
        return message;
    }
}
