package com.iot.platform.repository;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.iot.platform.mapper.AlarmMapper;
import com.iot.platform.model.Alarm;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AlarmRepositoryImplTest {

    @Mock
    private AlarmMapper mapper;

    @InjectMocks
    private AlarmRepositoryImpl repository;

    @Test
    void savePersistsAlarmColumnsInSysMessage() {
        when(mapper.selectOne(ArgumentMatchers.<Wrapper<Alarm>>any())).thenReturn(null);
        Alarm input = new Alarm();
        input.setUserId("user-1");
        input.setDeviceId("GW1");
        input.setRule("threshold:GW1:temp");
        input.setLevel("WARN");
        input.setMessage("temp 超限");

        Alarm saved = repository.save(input);

        ArgumentCaptor<Alarm> captor = ArgumentCaptor.forClass(Alarm.class);
        verify(mapper).insert(captor.capture());
        Alarm row = captor.getValue();
        assertNotNull(saved.getId());
        assertEquals("ALARM", row.getType());
        assertEquals(row.getId(), row.getRefId());
        assertEquals("user-1", row.getUserId());
        assertEquals("GW1", row.getDeviceId());
        assertEquals("threshold:GW1:temp", row.getRule());
        assertEquals("告警", row.getTitle());
        assertEquals("OPEN", row.getStatus());
        assertNotNull(row.getCreatedAt());
    }

    @Test
    void findByIdDerivesStatusFromResolvedAt() {
        Alarm row = new Alarm();
        row.setId("a1");
        row.setResolvedAt(new Date());
        when(mapper.selectOne(ArgumentMatchers.<Wrapper<Alarm>>any())).thenReturn(row);

        Alarm found = repository.findById("a1").orElseThrow();

        assertEquals("RESOLVED", found.getStatus());
    }

    @Test
    void identityFieldsAreSelectedSoResolveDoesNotOverwriteRecipient() throws Exception {
        for (String fieldName : new String[]{"userId", "type", "refId"}) {
            TableField annotation = Alarm.class.getDeclaredField(fieldName).getAnnotation(TableField.class);
            assertNotNull(annotation);
            assertTrue(annotation.select());
        }
    }

    @Test
    void existsOpenChecksUnresolvedAlarm() {
        when(mapper.selectCount(ArgumentMatchers.<Wrapper<Alarm>>any())).thenReturn(1L);

        assertTrue(repository.existsOpen("GW1", "threshold:GW1:temp"));
    }
}
