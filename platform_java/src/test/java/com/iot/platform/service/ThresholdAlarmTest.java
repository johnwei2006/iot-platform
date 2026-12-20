package com.iot.platform.service;

import com.iot.api.message.MessageFeignClient;
import com.iot.api.message.SendMessageRequest;
import com.iot.platform.model.Alarm;
import com.iot.platform.model.MetricThreshold;
import com.iot.platform.repository.AlarmRepository;
import com.iot.platform.repository.MetricThresholdRepository;
import com.iot.platform.service.converter.SensorMetadataRegistry;
import com.iot.platform.service.handler.ThresholdAlarmHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 阈值域单测：超限判定与超限告警联动（去重 + 统一消息通道）。 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ThresholdAlarmTest {

    @Mock
    private MetricThresholdRepository thresholdRepository;

    @Mock
    private AlarmRepository alarmRepository;

    @Mock
    private MessageFeignClient messageFeignClient;

    private ThresholdAlarmHandler handler() {
        ThresholdAlarmHandler handler = new ThresholdAlarmHandler(thresholdRepository, alarmRepository,
                new SensorMetadataRegistry(), null, null);
        ReflectionTestUtils.setField(handler, "messageFeignClient", messageFeignClient);
        ReflectionTestUtils.setField(handler, "alarmChannels", "WEB");
        return handler;
    }

    private MetricThreshold threshold(double min, double max) {
        MetricThreshold t = new MetricThreshold();
        t.setId("th1");
        t.setDeviceId("GW1");
        t.setMetric("temp");
        t.setMinValue(BigDecimal.valueOf(min));
        t.setMaxValue(BigDecimal.valueOf(max));
        t.setUpdatedBy("admin-1");
        return t;
    }

    @Test
    void exceedsChecksBothBounds() {
        MetricThreshold t = threshold(12, 34);
        assertTrue(ThresholdService.exceeds(t, 36.0));
        assertTrue(ThresholdService.exceeds(t, 10.0));
        assertFalse(ThresholdService.exceeds(t, 26.5));
        assertFalse(ThresholdService.exceeds(null, 36.0));
    }

    @Test
    void evaluateCreatesAlarmAndNotifiesOwnerOnce() {
        when(thresholdRepository.findAll(any())).thenReturn(List.of(threshold(12, 34)));
        when(alarmRepository.existsOpen("GW1", "threshold:GW1:temp")).thenReturn(false);
        when(alarmRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        handler().evaluate("GW1", "temp", 36.0);

        ArgumentCaptor<Alarm> captor = ArgumentCaptor.forClass(Alarm.class);
        verify(alarmRepository).save(captor.capture());
        assertEquals("OPEN", captor.getValue().getStatus());
        assertEquals("threshold:GW1:temp", captor.getValue().getRule());
        assertEquals("指标超限告警", captor.getValue().getTitle());
        assertEquals("admin-1", captor.getValue().getUserId());
        verify(messageFeignClient, times(1)).send(any(SendMessageRequest.class));

        // 已有未恢复同因告警时去重
        when(alarmRepository.existsOpen("GW1", "threshold:GW1:temp")).thenReturn(true);
        handler().evaluate("GW1", "temp", 37.0);
        verify(alarmRepository, times(1)).save(any());
        verify(messageFeignClient, times(1)).send(any(SendMessageRequest.class));
    }
}
