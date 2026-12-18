package com.proxy.test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.proxy.app.Constants;
import com.proxy.app.ProxyController;
import com.proxy.model.DownlinkTransportMessage;
import com.proxy.model.ServiceRequest;
import com.proxy.model.ServiceResponse;
import com.proxy.netty.ChannelRegistry;
import com.proxy.persistence.GatewayInfoService;
import com.proxy.persistence.model.GatewayInfo;
import com.proxy.transport.TransportDownlinkProcessor;

/**
 * ProxyController.downlink 的 eventId 边界校验轻量单测（无需 Spring 上下文）。
 */
public class ProxyControllerEventIdValidationTest {

    @Test
    public void downlinkRejectsNonPositiveEventId() throws Exception {
        final boolean[] called = {false};
        TransportDownlinkProcessor stub = new TransportDownlinkProcessor() {
            @Override
            public ServiceResponse process(DownlinkTransportMessage msg) {
                called[0] = true;
                return new ServiceResponse();
            }
        };
        ProxyController controller = new ProxyController();
        Field field = ProxyController.class.getDeclaredField("transportDownlinkProcessor");
        field.setAccessible(true);
        field.set(controller, stub);

        for (int invalidEventId : new int[]{0, -1}) {
            ServiceRequest request = new ServiceRequest();
            request.setGatewayId("30261203001");
            request.setEventId(invalidEventId);

            ServiceResponse response = controller.downlink(request);

            assertNotNull(response, "应返回错误响应而非抛异常");
            assertEquals(Constants.STATUS_ERROR, response.getStatus(), "status 应为 ERROR");
            assertEquals(Constants.SEND_FAILURE_ERROR_CODE_OTHER, response.getErrorCode(),
                    "errorCode 应为 OTHER");
            assertNotNull(response.getMessage(), "应包含错误信息");
        }
        assertFalse(called[0], "eventId<=0 不应调用 transportDownlinkProcessor");
    }

    @Test
    public void gatewayInfosReflectLiveChannelRegistry() throws Exception {
        GatewayInfo online = new GatewayInfo();
        online.setGatewayId("ONLINE-GATEWAY");
        online.setStatus(GatewayInfo.STATUS_OFFLINE);
        GatewayInfo offline = new GatewayInfo();
        offline.setGatewayId("OFFLINE-GATEWAY");
        offline.setStatus(GatewayInfo.STATUS_ONLINE);

        GatewayInfoService gatewayInfoService = mock(GatewayInfoService.class);
        when(gatewayInfoService.getAllGatewayInfo()).thenReturn(Arrays.asList(online, offline));
        ChannelRegistry channelRegistry = mock(ChannelRegistry.class);
        when(channelRegistry.isGatewayOnline("ONLINE-GATEWAY")).thenReturn(true);
        when(channelRegistry.isGatewayOnline("OFFLINE-GATEWAY")).thenReturn(false);

        ProxyController controller = new ProxyController();
        setField(controller, "gatewayInfoService", gatewayInfoService);
        setField(controller, "channelRegistry", channelRegistry);

        List<GatewayInfo> result = controller.queryAllGatewayInfo();

        assertEquals(2, result.size());
        assertEquals(GatewayInfo.STATUS_ONLINE, result.get(0).getStatus());
        assertEquals(GatewayInfo.STATUS_OFFLINE, result.get(1).getStatus());
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
