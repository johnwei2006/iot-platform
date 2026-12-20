package com.iot.messagemanager.monitor;

import com.iot.messagemanager.mapper.MsgDeliveryMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.Status;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MessageMonitorTest {

    @Mock private MsgDeliveryMapper deliveryMapper;

    @Test
    @SuppressWarnings("unchecked")
    void failedCountQueriesDeliveryTable() {
        MessageMonitorProperties properties = new MessageMonitorProperties();
        when(deliveryMapper.selectCount(any())).thenReturn(7L);

        MessageMonitorService service = new MessageMonitorService(deliveryMapper, properties);

        assertEquals(7L, service.failedCount());
        verify(deliveryMapper).selectCount(any());
    }

    @Test
    void thresholdIsInclusive() {
        MessageMonitorProperties properties = new MessageMonitorProperties();
        properties.setFailureThreshold(5);
        MessageMonitorService service = new MessageMonitorService(deliveryMapper, properties);

        assertTrue(service.isAlerting(5));
        assertFalse(service.isAlerting(4));
    }

    @Test
    void healthDownWhenThresholdExceeded() {
        MessageMonitorService service = org.mockito.Mockito.mock(MessageMonitorService.class);
        when(service.failedCount()).thenReturn(9L);
        when(service.isAlerting(9L)).thenReturn(true);
        when(service.windowMinutes()).thenReturn(10);
        when(service.threshold()).thenReturn(5L);

        Health health = new MessageDeliveryHealthIndicator(service).health();

        assertEquals(Status.DOWN, health.getStatus());
        assertEquals(9L, health.getDetails().get("failedDeliveries"));
    }
}
