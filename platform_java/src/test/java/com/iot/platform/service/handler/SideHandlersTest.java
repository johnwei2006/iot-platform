package com.iot.platform.service.handler;

import com.iot.platform.mq.UplinkMessage;
import com.iot.platform.realtime.GatewayRealtimeStatusService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class SideHandlersTest {

    @Test
    public void businessDispatcherWithoutConvertersIsNoOp() {
        new BusinessDispatcherHandler(Collections.<com.iot.platform.service.protocol.UplinkProtocolService>emptyList())
                .handle(new UplinkMessage());
    }

    @Test
    public void realtimeStatusDelegatesToService() {
        GatewayRealtimeStatusService service = mock(GatewayRealtimeStatusService.class);
        UplinkMessage up = new UplinkMessage();

        new RealtimeStatusHandler(provider(service)).handle(up);

        verify(service).refresh(up);
    }

    @Test
    public void missingRealtimeStatusServiceIsNoOp() {
        new RealtimeStatusHandler(provider(null)).handle(new UplinkMessage());
    }

    @Test
    public void sideHandlersAreBestEffortAndNamed() {
        UplinkHandler dispatcher =
                new BusinessDispatcherHandler(Collections.<com.iot.platform.service.protocol.UplinkProtocolService>emptyList());
        UplinkHandler realtime = new RealtimeStatusHandler(provider(null));

        assertFalse(dispatcher.critical());
        assertFalse(realtime.critical());
        assertEquals("businessDispatcher", dispatcher.name());
        assertEquals("realtimeStatus", realtime.name());
    }

    @SuppressWarnings("unchecked")
    private <T> ObjectProvider<T> provider(T value) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }
}
