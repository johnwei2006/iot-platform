package com.iot.platform.service.control;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.iot.platform.mapper.ThirdDeviceMappingMapper;
import com.iot.platform.model.Gateway;
import com.iot.platform.model.Node;
import com.iot.platform.model.ThirdDeviceMapping;
import com.iot.platform.mq.DownlinkMessage;
import com.iot.platform.repository.ControlLogRepository;
import com.iot.platform.repository.gateway.GatewayRepository;
import com.iot.platform.repository.node.NodeRepository;
import com.iot.platform.service.DownlinkService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class ControlThirdDownlinkRoutingTest {

    @Mock
    private DownlinkService downlinkService;
    @Mock
    private ControlLogRepository controlLogRepository;
    @Mock
    private NodeRepository nodeRepository;
    @Mock
    private GatewayRepository gatewayRepository;
    @Mock
    private ThirdDeviceMappingMapper thirdDeviceMappingMapper;

    @Test
    public void thirdGatewayBuildsThirdDownlinkContract() {
        Node node = new Node();
        node.setNodeCode("JSY_GW_K1");
        node.setGatewayCode("JSY_GW");
        when(nodeRepository.findByNodeCode("JSY_GW_K1")).thenReturn(Optional.of(node));

        Gateway gateway = new Gateway();
        gateway.setDeviceId("JSY_GW");
        gateway.setGatewayKind("THIRD_REST");
        gateway.setVendorCode("JSY");
        when(gatewayRepository.findByDeviceId("JSY_GW")).thenReturn(Optional.of(gateway));

        ThirdDeviceMapping mapping = new ThirdDeviceMapping();
        mapping.setVendorCode("JSY");
        mapping.setExternalDeviceId("E1");
        mapping.setControlNodeCode("JSY_GW_K1");
        when(thirdDeviceMappingMapper.selectOne(any())).thenReturn(mapping);
        when(controlLogRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        ControlExecutionService service = new ControlExecutionService(downlinkService, controlLogRepository,
                nodeRepository, new ObjectMapper(), gatewayRepository, thirdDeviceMappingMapper);
        GatewayEntry entry = new GatewayEntry("c1", "JSY_GW_K1", 1, "阀门", "VALVE");

        service.executeDevice(entry, "OPEN", "1", null, null, "MANUAL", null, null);

        ArgumentCaptor<DownlinkMessage> captor = ArgumentCaptor.forClass(DownlinkMessage.class);
        verify(downlinkService).send(captor.capture());
        DownlinkMessage message = captor.getValue();
        assertEquals("THIRD_REST", message.getTargetKind());
        assertEquals("JSY", message.getVendorCode());
        assertEquals("JSY_GW", message.getGatewayCode());
        assertEquals("c1", message.getDeviceCode());
        assertEquals("E1", message.getExternalDeviceId());
        assertEquals("ON", message.getAction());
        assertEquals(1, message.getValue().intValue());
        assertEquals(1, message.getChannel().intValue());
        assertTrue(message.getEventId() > 0);
    }

    @Test
    public void ia100gSetpointAndModeActionsAreForwardedRaw() {
        Node node = new Node();
        node.setNodeCode("IA100G_GW_K1");
        node.setGatewayCode("IA100G_GW");
        when(nodeRepository.findByNodeCode("IA100G_GW_K1")).thenReturn(Optional.of(node));

        Gateway gateway = new Gateway();
        gateway.setDeviceId("IA100G_GW");
        gateway.setGatewayKind("THIRD_REST");
        gateway.setVendorCode("TPP1031");
        when(gatewayRepository.findByDeviceId("IA100G_GW")).thenReturn(Optional.of(gateway));

        ThirdDeviceMapping mapping = new ThirdDeviceMapping();
        mapping.setVendorCode("TPP1031");
        mapping.setExternalDeviceId("IA100G001");
        mapping.setControlNodeCode("IA100G_GW_K1");
        when(thirdDeviceMappingMapper.selectOne(any())).thenReturn(mapping);
        when(controlLogRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        ControlExecutionService service = new ControlExecutionService(downlinkService, controlLogRepository,
                nodeRepository, new ObjectMapper(), gatewayRepository, thirdDeviceMappingMapper);
        GatewayEntry entry = new GatewayEntry("c1", "IA100G_GW_K1", 1, "臭氧浓度设定", "IA100G");

        service.executeDevice(entry, "SET_OZONE", "150", null, null, "MANUAL", null, null);
        service.executeDevice(entry, "MODE_AUTO", "1", null, null, "MANUAL", null, null);

        ArgumentCaptor<DownlinkMessage> captor = ArgumentCaptor.forClass(DownlinkMessage.class);
        verify(downlinkService, org.mockito.Mockito.times(2)).send(captor.capture());
        DownlinkMessage setpoint = captor.getAllValues().get(0);
        assertEquals("TPP1031", setpoint.getVendorCode());
        assertEquals("SET_OZONE", setpoint.getAction());
        assertEquals(150, setpoint.getValue().intValue());

        DownlinkMessage mode = captor.getAllValues().get(1);
        assertEquals("MODE_AUTO", mode.getAction());
        assertEquals(1, mode.getValue().intValue());
    }
}
