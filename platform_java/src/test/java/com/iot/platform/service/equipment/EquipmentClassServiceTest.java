package com.iot.platform.service.equipment;

import com.iot.platform.model.EquipmentClass;
import com.iot.platform.model.EquipmentPartClass;
import com.iot.platform.model.EquipmentPartClassDevice;
import com.iot.platform.model.EquipmentPartClassSensor;
import com.iot.platform.model.dto.EquipmentDtos;
import com.iot.platform.repository.equipment.EquipmentClassRepository;
import com.iot.platform.repository.equipment.EquipmentPartRepository;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class EquipmentClassServiceTest {

    @Mock
    private EquipmentClassRepository repository;

    @Mock
    private EquipmentPartRepository partRepository;

    @InjectMocks
    private EquipmentClassService service;

    private static EquipmentDtos.EquipmentTypeSaveRequest request(String code) {
        EquipmentDtos.EquipmentTypeSaveRequest request = new EquipmentDtos.EquipmentTypeSaveRequest();
        request.setCode(code);
        request.setDefaultName("默认名称");
        request.setUiPageName("装备页面");
        return request;
    }

    private static EquipmentClass type() {
        EquipmentClass type = new EquipmentClass();
        type.setId("type-1");
        type.setCode("ABC123");
        return type;
    }

    private static EquipmentPartClass partClass() {
        EquipmentPartClass partClass = new EquipmentPartClass();
        partClass.setId("part-class-1");
        partClass.setEquipmentClassCode("ABC123");
        partClass.setPartClassCode("PC01");
        partClass.setPartDefaultName("主机");
        return partClass;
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
    public void listFillsPartCounts() {
        EquipmentClass type = new EquipmentClass();
        type.setCode("ABC123");
        when(repository.findAll()).thenReturn(List.of(type));
        when(repository.countPartClassesByClassCode()).thenReturn(Map.of("ABC123", 4));

        List<EquipmentClass> result = service.list();

        assertEquals(1, result.size());
        assertEquals(4, result.get(0).getPartCount());
    }

    @Test
    public void createPersistsNormalizedIcon() {
        EquipmentClass saved = new EquipmentClass();
        saved.setCode("ABC123");
        when(repository.findByCode("ABC123")).thenReturn(Optional.of(saved));
        when(repository.save(any(EquipmentClass.class))).thenAnswer(inv -> inv.getArgument(0));
        when(partRepository.findPartClassesByEquipmentClass("ABC123")).thenReturn(List.of());

        EquipmentDtos.EquipmentTypeSaveRequest request = request("ABC123");
        request.setIcon("  pump  ");
        service.create(request, "user-1");

        ArgumentCaptor<EquipmentClass> captor = ArgumentCaptor.forClass(EquipmentClass.class);
        verify(repository).save(captor.capture());
        assertEquals("pump", captor.getValue().getIcon());
    }

    @Test
    public void deleteRejectsTypeInUse() {
        when(repository.findByCode("ABC123")).thenReturn(Optional.of(type()));
        when(repository.countByClassCode("ABC123")).thenReturn(2);

        assertThrows(IllegalStateException.class, () -> service.delete("ABC123"));
        verify(repository, never()).deleteByCode(anyString());
    }

    @Test
    public void deleteCascadesPartClasses() {
        when(repository.findByCode("ABC123")).thenReturn(Optional.of(type()));
        when(repository.countByClassCode("ABC123")).thenReturn(0);

        service.delete("ABC123");

        verify(partRepository).deletePartClassesByEquipmentClass("ABC123");
        verify(repository).deleteByCode("ABC123");
    }

    @Test
    public void updateNormalizesCodeAndKeepsBasicFieldsOnly() {
        EquipmentClass saved = type();
        when(repository.findByCode("ABC123")).thenReturn(Optional.of(saved));
        when(repository.save(any(EquipmentClass.class))).thenAnswer(inv -> inv.getArgument(0));
        when(partRepository.findPartClassesByEquipmentClass("ABC123")).thenReturn(List.of());

        service.update("abc123", request("ABC123"));

        ArgumentCaptor<EquipmentClass> captor = ArgumentCaptor.forClass(EquipmentClass.class);
        verify(repository).save(captor.capture());
        assertEquals("ABC123", captor.getValue().getCode());
        assertEquals("默认名称", captor.getValue().getDefaultName());
    }

    @Test
    public void createPartClassRejectsInvalidCode() {
        when(repository.findByCode("ABC123")).thenReturn(Optional.of(type()));
        EquipmentDtos.PartClassSaveRequest request = new EquipmentDtos.PartClassSaveRequest();
        request.setCode("P");
        assertThrows(IllegalArgumentException.class, () -> service.createPartClass("ABC123", request, "user-1"));
        request.setCode("PART-01");
        assertThrows(IllegalArgumentException.class, () -> service.createPartClass("ABC123", request, "user-1"));
    }

    @Test
    public void createPartClassRejectsDuplicateCode() {
        when(repository.findByCode("ABC123")).thenReturn(Optional.of(type()));
        when(partRepository.existsPartClassByCode("PC01", null)).thenReturn(true);
        EquipmentDtos.PartClassSaveRequest request = new EquipmentDtos.PartClassSaveRequest();
        request.setCode("pc01");
        assertThrows(IllegalArgumentException.class, () -> service.createPartClass("ABC123", request, "user-1"));
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void createPartClassNormalizesCodeAndReplacesSpecs() {
        when(repository.findByCode("ABC123")).thenReturn(Optional.of(type()));
        when(partRepository.existsPartClassByCode("PC01", null)).thenReturn(false);
        java.util.concurrent.atomic.AtomicReference<EquipmentPartClass> savedRef =
                new java.util.concurrent.atomic.AtomicReference<>();
        when(partRepository.savePartClass(any(EquipmentPartClass.class))).thenAnswer(inv -> {
            savedRef.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        when(partRepository.findPartClassByCode("PC01"))
                .thenAnswer(inv -> Optional.ofNullable(savedRef.get()));
        when(partRepository.findSpecSensorsByPartClassCode("PC01")).thenReturn(List.of());
        when(partRepository.findSpecDevicesByPartClassCode("PC01")).thenReturn(List.of());

        EquipmentDtos.PartClassSaveRequest request = new EquipmentDtos.PartClassSaveRequest();
        request.setCode(" pc01 ");
        request.setDefaultName("主机");
        request.setSeq(2);
        EquipmentDtos.TypeMemberRequest sensorRule = new EquipmentDtos.TypeMemberRequest();
        sensorRule.setSensorClassType("S1");
        sensorRule.setDefaultName("默认传感器");
        request.setSensors(List.of(sensorRule));
        EquipmentDtos.TypeMemberRequest deviceRule = new EquipmentDtos.TypeMemberRequest();
        deviceRule.setDeviceClassType("D1");
        request.setDevices(List.of(deviceRule));

        EquipmentDtos.PartClassDetail detail = service.createPartClass("ABC123", request, "user-1");

        assertEquals("PC01", detail.getPartClass().getPartClassCode());
        assertEquals(2, detail.getPartClass().getSeq());
        ArgumentCaptor<List<EquipmentPartClassSensor>> sensors = ArgumentCaptor.forClass((Class) List.class);
        ArgumentCaptor<List<EquipmentPartClassDevice>> devices = ArgumentCaptor.forClass((Class) List.class);
        verify(partRepository).replaceSpecSensors(eq("PC01"), sensors.capture());
        verify(partRepository).replaceSpecDevices(eq("PC01"), devices.capture());
        assertEquals(1, sensors.getValue().size());
        assertEquals("S1", sensors.getValue().get(0).getSensorClassType());
        assertEquals("PC01", sensors.getValue().get(0).getPartClassCode());
        assertEquals(1, devices.getValue().size());
        assertEquals("D1", devices.getValue().get(0).getDeviceClassType());
    }

    @Test
    public void updatePartClassRejectsCodeChange() {
        when(repository.findByCode("ABC123")).thenReturn(Optional.of(type()));
        when(partRepository.findPartClassByCode("PC01")).thenReturn(Optional.of(partClass()));
        EquipmentDtos.PartClassSaveRequest request = new EquipmentDtos.PartClassSaveRequest();
        request.setCode("PC02");
        assertThrows(IllegalArgumentException.class,
                () -> service.updatePartClass("ABC123", "PC01", request));
    }

    @Test
    public void requirePartClassRejectsForeignPartClass() {
        when(repository.findByCode("ABC123")).thenReturn(Optional.of(type()));
        EquipmentPartClass foreign = partClass();
        foreign.setEquipmentClassCode("ZZZ999");
        when(partRepository.findPartClassByCode("PC01")).thenReturn(Optional.of(foreign));

        assertThrows(IllegalArgumentException.class, () -> service.requirePartClass("ABC123", "PC01"));
    }

    @Test
    public void deletePartClassRejectsWhenReferencedByEquipment() {
        when(repository.findByCode("ABC123")).thenReturn(Optional.of(type()));
        when(partRepository.findPartClassByCode("PC01")).thenReturn(Optional.of(partClass()));
        when(partRepository.countPartsByPartClassCode("PC01")).thenReturn(2);

        assertThrows(IllegalStateException.class, () -> service.deletePartClass("ABC123", "PC01"));
        verify(partRepository, never()).deletePartClassByCode(anyString());
    }
}
