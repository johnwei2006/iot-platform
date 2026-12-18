package com.iot.platform.service.equipment;

import com.iot.platform.model.DeviceCtrl;
import com.iot.platform.model.Equipment;
import com.iot.platform.model.EquipmentClass;
import com.iot.platform.model.EquipmentClassDevice;
import com.iot.platform.model.EquipmentClassSensor;
import com.iot.platform.model.EquipmentDevice;
import com.iot.platform.model.EquipmentSensor;
import com.iot.platform.model.Sensor;
import com.iot.platform.model.dto.EquipmentDtos;
import com.iot.platform.repository.equipment.EquipmentClassRepository;
import com.iot.platform.repository.equipment.EquipmentRepository;
import com.iot.platform.service.device.DeviceCtrlService;
import com.iot.platform.service.sensor.SensorService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class EquipmentServiceTest {

    @Mock
    private EquipmentRepository repository;
    @Mock
    private EquipmentClassRepository classRepository;
    @Mock
    private EquipmentClassService classService;
    @Mock
    private SensorService sensorService;
    @Mock
    private DeviceCtrlService deviceCtrlService;

    @InjectMocks
    private EquipmentService service;

    private static EquipmentClass type() {
        EquipmentClass type = new EquipmentClass();
        type.setId("type-1");
        type.setCode("ABC123");
        return type;
    }

    @Test
    public void listUsesOrgPrefix() {
        when(repository.findByOrgPrefix("000002")).thenReturn(List.of());
        service.list("000002");
        verify(repository).findByOrgPrefix("000002");
    }

    @Test
    public void listFillsMemberCounts() {
        Equipment equipment = new Equipment();
        equipment.setId("eq-1");
        when(repository.findAll()).thenReturn(List.of(equipment));
        when(repository.countSensorsByEquipmentIds()).thenReturn(Map.of("eq-1", 5));
        when(repository.countDevicesByEquipmentIds()).thenReturn(Map.of("eq-1", 3));

        List<Equipment> result = service.list(null);

        assertEquals(1, result.size());
        assertEquals(5, result.get(0).getSensorCount());
        assertEquals(3, result.get(0).getDeviceCount());
    }

    @Test
    public void listForSuperAdminIsUnfiltered() {
        when(repository.findAll()).thenReturn(List.of());
        service.list(null);
        verify(repository).findAll();
    }

    @Test
    public void availableMembersAreFilteredByClassType() {
        EquipmentClassSensor sensorRule = new EquipmentClassSensor();
        sensorRule.setSensorClassType("S1");
        EquipmentClassDevice deviceRule = new EquipmentClassDevice();
        deviceRule.setDeviceClassType("D1");
        when(classService.require("ABC123")).thenReturn(type());
        when(classRepository.findSensorsByClassCode("ABC123")).thenReturn(List.of(sensorRule));
        when(classRepository.findDevicesByClassCode("ABC123")).thenReturn(List.of(deviceRule));

        Sensor matching = new Sensor();
        matching.setId("s1");
        matching.setSensorCode("SNS-1");
        matching.setSensorClassType("S1");
        Sensor other = new Sensor();
        other.setId("s2");
        other.setSensorCode("SNS-2");
        other.setSensorClassType("S2");
        DeviceCtrl device = new DeviceCtrl();
        device.setId("d1");
        device.setDeviceCode("DEV-1");
        device.setDeviceClassType("D1");
        DeviceCtrl otherDevice = new DeviceCtrl();
        otherDevice.setId("d2");
        otherDevice.setDeviceCode("DEV-2");
        otherDevice.setDeviceClassType("D2");
        when(sensorService.listByAreaAndOrg(null, "000002")).thenReturn(List.of(matching, other));
        when(deviceCtrlService.listByAreaAndOrg(null, "000002")).thenReturn(List.of(device, otherDevice));

        EquipmentDtos.AvailableMembers members = service.availableMembers("ABC123", "000002");

        assertEquals(1, members.getSensors().size());
        assertEquals("SNS-1", members.getSensors().get(0).getSensorCode());
        assertEquals(1, members.getDevices().size());
        assertEquals("DEV-1", members.getDevices().get(0).getDeviceCode());
    }

    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void createCopiesMemberCodesAndForcesCreatorOrg() {
        EquipmentClassSensor sensorRule = new EquipmentClassSensor();
        sensorRule.setSensorClassType("S1");
        sensorRule.setDefaultName("默认传感器");
        EquipmentClassDevice deviceRule = new EquipmentClassDevice();
        deviceRule.setDeviceClassType("D1");
        deviceRule.setDefaultName("默认设备");
        when(classService.require("ABC123")).thenReturn(type());
        when(classRepository.findSensorsByClassCode("ABC123")).thenReturn(List.of(sensorRule));
        when(classRepository.findDevicesByClassCode("ABC123")).thenReturn(List.of(deviceRule));

        Sensor sensor = new Sensor();
        sensor.setId("s1");
        sensor.setSensorCode("SNS-1");
        sensor.setSensorName("土壤温度");
        sensor.setSensorClassType("S1");
        sensor.setOrgCode("000002");
        DeviceCtrl device = new DeviceCtrl();
        device.setId("d1");
        device.setDeviceCode("DEV-1");
        device.setDeviceName("风机");
        device.setDeviceClassType("D1");
        device.setOrgCode("000002");
        when(sensorService.get("s1")).thenReturn(Optional.of(sensor));
        when(deviceCtrlService.get("d1")).thenReturn(Optional.of(device));

        final Equipment[] saved = new Equipment[1];
        when(repository.save(any(Equipment.class))).thenAnswer(invocation -> {
            Equipment entity = invocation.getArgument(0);
            entity.setId("eq-1");
            saved[0] = entity;
            return entity;
        });
        when(repository.findById("eq-1")).thenAnswer(invocation -> Optional.of(saved[0]));

        EquipmentDtos.EquipmentMemberRequest sensorMember = new EquipmentDtos.EquipmentMemberRequest();
        sensorMember.setSensorId("s1");
        EquipmentDtos.EquipmentMemberRequest deviceMember = new EquipmentDtos.EquipmentMemberRequest();
        deviceMember.setDeviceId("d1");
        EquipmentDtos.EquipmentSaveRequest request = new EquipmentDtos.EquipmentSaveRequest();
        request.setOrgCode("999999");
        request.setClassCode("ABC123");
        request.setName("测试装备");
        request.setSensors(List.of(sensorMember));
        request.setDevices(List.of(deviceMember));

        service.create(request, "user-1", "000002", "000002", false);

        assertEquals("000002", saved[0].getOrgCode());
        assertTrue(saved[0].getCode().startsWith("EQ"));
        ArgumentCaptor<List<EquipmentSensor>> sensors = ArgumentCaptor.forClass((Class) List.class);
        ArgumentCaptor<List<EquipmentDevice>> devices = ArgumentCaptor.forClass((Class) List.class);
        verify(repository).replaceSensors(eq("eq-1"), sensors.capture());
        verify(repository).replaceDevices(eq("eq-1"), devices.capture());
        assertEquals("SNS-1", sensors.getValue().get(0).getSensorCode());
        assertEquals("默认传感器", sensors.getValue().get(0).getName());
        assertEquals("DEV-1", devices.getValue().get(0).getDeviceCode());
        assertEquals("默认设备", devices.getValue().get(0).getName());
    }

    @Test
    public void updateChangesCodeWhenUnique() {
        Equipment existing = new Equipment();
        existing.setId("eq-1");
        existing.setCode("EQOLD001");
        existing.setClassCode("ABC123");
        when(repository.findById("eq-1")).thenReturn(Optional.of(existing));
        when(repository.existsByCode("EQCUSTOM1", "eq-1")).thenReturn(false);
        when(repository.save(any(Equipment.class))).thenAnswer(inv -> inv.getArgument(0));

        EquipmentDtos.EquipmentSaveRequest request = new EquipmentDtos.EquipmentSaveRequest();
        request.setCode(" EQCUSTOM1 ");
        request.setName("改名");
        request.setSensors(List.of());
        request.setDevices(List.of());

        service.update("eq-1", request, "user-1", "000002", "000002", false);

        assertEquals("EQCUSTOM1", existing.getCode());
        assertEquals("改名", existing.getName());
    }

    @Test
    public void updateSuperAdminChangesOrgCode() {
        Equipment existing = new Equipment();
        existing.setId("eq-1");
        existing.setCode("EQOLD001");
        existing.setClassCode("ABC123");
        existing.setOrgCode(null);
        when(repository.findById("eq-1")).thenReturn(Optional.of(existing));
        when(repository.save(any(Equipment.class))).thenAnswer(inv -> inv.getArgument(0));

        EquipmentDtos.EquipmentSaveRequest request = new EquipmentDtos.EquipmentSaveRequest();
        request.setOrgCode(" 000002 ");
        request.setName("改名");
        request.setSensors(List.of());
        request.setDevices(List.of());

        service.update("eq-1", request, "user-1", "000001", null, true);

        assertEquals("000002", existing.getOrgCode());
        assertEquals("改名", existing.getName());
    }

    @Test
    public void updateNonSuperAdminForcesOwnOrgCode() {
        Equipment existing = new Equipment();
        existing.setId("eq-1");
        existing.setCode("EQOLD001");
        existing.setClassCode("ABC123");
        existing.setOrgCode("000002");
        when(repository.findById("eq-1")).thenReturn(Optional.of(existing));
        when(repository.save(any(Equipment.class))).thenAnswer(inv -> inv.getArgument(0));

        EquipmentDtos.EquipmentSaveRequest request = new EquipmentDtos.EquipmentSaveRequest();
        request.setOrgCode("000003");
        request.setName("改名");
        request.setSensors(List.of());
        request.setDevices(List.of());

        service.update("eq-1", request, "user-1", "000002", "000002", false);

        assertEquals("000002", existing.getOrgCode());
    }

    @Test
    public void updateRejectsDuplicateCode() {
        Equipment existing = new Equipment();
        existing.setId("eq-1");
        existing.setCode("EQOLD001");
        existing.setClassCode("ABC123");
        when(repository.findById("eq-1")).thenReturn(Optional.of(existing));
        when(repository.existsByCode("EQDUP001", "eq-1")).thenReturn(true);

        EquipmentDtos.EquipmentSaveRequest request = new EquipmentDtos.EquipmentSaveRequest();
        request.setCode("EQDUP001");
        request.setName("改名");
        request.setSensors(List.of());
        request.setDevices(List.of());

        assertThrows(IllegalArgumentException.class,
                () -> service.update("eq-1", request, "user-1", "000002", "000002", false));
    }

    @Test
    public void generateCodeIncrementsDailySequence() {
        String day = LocalDate.now().format(DateTimeFormatter.ofPattern("yyMMdd"));
        when(repository.maxCodeByPrefix(anyString())).thenReturn("EQ" + day + "007");
        assertEquals("EQ" + day + "008", service.generateCode());
    }
}
