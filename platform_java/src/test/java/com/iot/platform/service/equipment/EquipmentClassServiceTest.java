package com.iot.platform.service.equipment;

import com.iot.platform.model.EquipmentClass;
import com.iot.platform.model.EquipmentClassDevice;
import com.iot.platform.model.EquipmentClassSensor;
import com.iot.platform.model.dto.EquipmentDtos;
import com.iot.platform.repository.equipment.EquipmentClassRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class EquipmentClassServiceTest {

    @Mock
    private EquipmentClassRepository repository;

    @InjectMocks
    private EquipmentClassService service;

    private static EquipmentDtos.EquipmentTypeSaveRequest request(String code) {
        EquipmentDtos.EquipmentTypeSaveRequest request = new EquipmentDtos.EquipmentTypeSaveRequest();
        request.setCode(code);
        request.setDefaultName("默认名称");
        request.setUiPageName("装备页面");
        return request;
    }

    @Test
    public void createRejectsInvalidCode() {
        assertThrows(IllegalArgumentException.class, () -> service.create(request("ABC12"), "user-1"));
        assertThrows(IllegalArgumentException.class, () -> service.create(request("ABC-123"), "user-1"));
    }

    @Test
    public void createRejectsDuplicateCode() {
        when(repository.existsByCode("ABC123", null)).thenReturn(true);
        assertThrows(IllegalArgumentException.class, () -> service.create(request("ABC123"), "user-1"));
    }

    @Test
    public void listFillsRuleCounts() {
        EquipmentClass type = new EquipmentClass();
        type.setCode("ABC123");
        when(repository.findAll()).thenReturn(List.of(type));
        when(repository.countSensorRulesByClassCode()).thenReturn(Map.of("ABC123", 5));
        when(repository.countDeviceRulesByClassCode()).thenReturn(Map.of("ABC123", 3));

        List<EquipmentClass> result = service.list();

        assertEquals(1, result.size());
        assertEquals(5, result.get(0).getSensorCount());
        assertEquals(3, result.get(0).getDeviceCount());
    }

    @Test
    public void createPersistsNormalizedIcon() {
        EquipmentClass saved = new EquipmentClass();
        saved.setCode("ABC123");
        when(repository.findByCode("ABC123")).thenReturn(Optional.of(saved));
        when(repository.save(any(EquipmentClass.class))).thenAnswer(inv -> inv.getArgument(0));

        EquipmentDtos.EquipmentTypeSaveRequest request = request("ABC123");
        request.setIcon("  pump  ");
        service.create(request, "user-1");

        ArgumentCaptor<EquipmentClass> captor = ArgumentCaptor.forClass(EquipmentClass.class);
        verify(repository).save(captor.capture());
        assertEquals("pump", captor.getValue().getIcon());
    }

    @Test
    public void deleteRejectsTypeInUse() {
        EquipmentClass type = new EquipmentClass();
        type.setCode("ABC123");
        when(repository.findByCode("ABC123")).thenReturn(Optional.of(type));
        when(repository.countByClassCode("ABC123")).thenReturn(2);

        assertThrows(IllegalStateException.class, () -> service.delete("ABC123"));
        verify(repository, never()).deleteByCode(anyString());
    }

    @Test
    @SuppressWarnings("unchecked")
    public void updateNormalizesCodeAndReplacesChildren() {
        EquipmentClass type = new EquipmentClass();
        type.setId("type-1");
        type.setCode("ABC123");
        when(repository.findByCode("ABC123")).thenReturn(Optional.of(type));
        when(repository.save(any(EquipmentClass.class))).thenAnswer(inv -> inv.getArgument(0));

        EquipmentDtos.EquipmentTypeSaveRequest request = request("abc123");
        EquipmentDtos.TypeMemberRequest sensorRule = new EquipmentDtos.TypeMemberRequest();
        sensorRule.setSensorClassType("S1");
        sensorRule.setDefaultName("默认传感器");
        request.setSensors(List.of(sensorRule));
        EquipmentDtos.TypeMemberRequest deviceRule = new EquipmentDtos.TypeMemberRequest();
        deviceRule.setDeviceClassType("D1");
        request.setDevices(List.of(deviceRule));

        service.update("ABC123", request);

        ArgumentCaptor<List<EquipmentClassSensor>> sensors = ArgumentCaptor.forClass((Class) List.class);
        ArgumentCaptor<List<EquipmentClassDevice>> devices = ArgumentCaptor.forClass((Class) List.class);
        verify(repository).replaceSensors(org.mockito.ArgumentMatchers.eq("ABC123"), sensors.capture());
        verify(repository).replaceDevices(org.mockito.ArgumentMatchers.eq("ABC123"), devices.capture());
        assertEquals(1, sensors.getValue().size());
        assertEquals("ABC123", sensors.getValue().get(0).getClassCode());
        assertEquals("S1", sensors.getValue().get(0).getSensorClassType());
        assertEquals(1, devices.getValue().size());
        assertEquals("D1", devices.getValue().get(0).getDeviceClassType());
    }
}
