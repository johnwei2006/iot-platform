package com.iot.platform.service.equipment;

import com.iot.platform.model.DeviceCtrl;
import com.iot.platform.model.Equipment;
import com.iot.platform.model.EquipmentClass;
import com.iot.platform.model.EquipmentPart;
import com.iot.platform.model.EquipmentPartClass;
import com.iot.platform.model.EquipmentPartClassDevice;
import com.iot.platform.model.EquipmentPartClassSensor;
import com.iot.platform.model.EquipmentPartDevice;
import com.iot.platform.model.EquipmentPartSensor;
import com.iot.platform.model.Sensor;
import com.iot.platform.model.dto.EquipmentDtos;
import com.iot.platform.repository.equipment.EquipmentPartRepository;
import com.iot.platform.repository.equipment.EquipmentRepository;
import com.iot.platform.service.device.DeviceCtrlService;
import com.iot.platform.service.sensor.SensorService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 装备实例：由装备类型创建，成员按部件类型规格与机构范围筛选，部件整体覆盖写入。 */
@Service
public class EquipmentService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyMMdd");

    @Autowired
    private EquipmentRepository repository;
    @Autowired
    private EquipmentPartRepository partRepository;
    @Autowired
    private EquipmentClassService classService;
    @Autowired
    private SensorService sensorService;
    @Autowired
    private DeviceCtrlService deviceCtrlService;

    public List<Equipment> list(String orgPrefix) {
        List<Equipment> rows = orgPrefix == null ? repository.findAll() : repository.findByOrgPrefix(orgPrefix);
        if (rows == null || rows.isEmpty()) {
            return rows;
        }
        Map<String, Integer> partCounts = repository.countPartsByEquipmentIds();
        for (Equipment row : rows) {
            row.setPartCount(partCounts.getOrDefault(row.getId(), 0));
        }
        return rows;
    }

    public Equipment getRaw(String id) {
        return repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("equipment not found: " + id));
    }

    public EquipmentDtos.EquipmentDetail detail(String id) {
        Equipment equipment = getRaw(id);
        EquipmentDtos.EquipmentDetail detail = new EquipmentDtos.EquipmentDetail();
        detail.setEquipment(equipment);
        List<EquipmentDtos.EquipmentPartDetail> parts = new ArrayList<>();
        List<EquipmentPartSensor> flatSensors = new ArrayList<>();
        List<EquipmentPartDevice> flatDevices = new ArrayList<>();
        for (EquipmentPart part : partRepository.findPartsByEquipmentId(id)) {
            List<EquipmentPartSensor> sensors = partRepository.findSensorsByPartId(part.getId());
            List<EquipmentPartDevice> devices = partRepository.findDevicesByPartId(part.getId());
            part.setSensorCount(sensors.size());
            part.setDeviceCount(devices.size());
            EquipmentDtos.EquipmentPartDetail partDetail = new EquipmentDtos.EquipmentPartDetail();
            partDetail.setPart(part);
            partDetail.setSensors(sensors);
            partDetail.setDevices(devices);
            parts.add(partDetail);
            flatSensors.addAll(sensors);
            flatDevices.addAll(devices);
        }
        detail.setParts(parts);
        // 兼容展平视图：详情容器页/个性化页（fertilizer/ia100g）按成员小类匹配槽位。
        detail.setSensors(flatSensors);
        detail.setDevices(flatDevices);
        return detail;
    }

    public String nextCode(String classCode) {
        classService.require(classCode);
        return generateCode();
    }

    /** 候选成员：先按机构范围取数，再按部件类型定义的小类过滤。 */
    public EquipmentDtos.AvailableMembers availableMembers(String classCode, String partClassCode, String orgPrefix) {
        classService.require(classCode);
        EquipmentPartClass partClass = classService.requirePartClass(classCode, partClassCode);
        Set<String> sensorTypes = new HashSet<>();
        for (EquipmentPartClassSensor row : partRepository.findSpecSensorsByPartClassCode(partClass.getPartClassCode())) {
            if (row.getSensorClassType() != null && !row.getSensorClassType().isBlank()) {
                sensorTypes.add(row.getSensorClassType().trim());
            }
        }
        Set<String> deviceTypes = new HashSet<>();
        for (EquipmentPartClassDevice row : partRepository.findSpecDevicesByPartClassCode(partClass.getPartClassCode())) {
            if (row.getDeviceClassType() != null && !row.getDeviceClassType().isBlank()) {
                deviceTypes.add(row.getDeviceClassType().trim());
            }
        }
        List<Sensor> sensors = sensorService.listByAreaAndOrg(null, orgPrefix).stream()
                .filter(s -> sensorTypes.contains(s.getSensorClassType()))
                .toList();
        List<DeviceCtrl> devices = deviceCtrlService.listByAreaAndOrg(null, orgPrefix).stream()
                .filter(d -> deviceTypes.contains(d.getDeviceClassType()))
                .toList();
        EquipmentDtos.AvailableMembers members = new EquipmentDtos.AvailableMembers();
        members.setSensors(sensors);
        members.setDevices(devices);
        return members;
    }

    @Transactional
    public EquipmentDtos.EquipmentDetail create(EquipmentDtos.EquipmentSaveRequest request,
                                                String subject,
                                                String creatorOrgCode,
                                                String orgPrefix,
                                                boolean superAdmin) {
        if (request == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        EquipmentClass type = classService.require(request.getClassCode());
        String orgCode = superAdmin ? trimToNull(request.getOrgCode()) : trimToNull(creatorOrgCode);
        if (!superAdmin && orgCode == null) {
            throw new IllegalArgumentException("当前用户未绑定机构，不能创建装备");
        }
        Date now = new Date();
        Equipment equipment = new Equipment();
        equipment.setOrgCode(orgCode);
        equipment.setClassCode(type.getCode());
        equipment.setCode(generateCode());
        equipment.setName(request.getName());
        equipment.setUiPageName(request.getUiPageName());
        applyLocation(equipment, request);
        equipment.setCreateTime(now);
        equipment.setUpdateBy(subject);
        equipment.setUpdateTime(now);
        repository.save(equipment);
        replaceParts(equipment, request, orgPrefix);
        return detail(equipment.getId());
    }

    @Transactional
    public EquipmentDtos.EquipmentDetail update(String id,
                                                EquipmentDtos.EquipmentSaveRequest request,
                                                String subject,
                                                String currentOrgCode,
                                                String orgPrefix,
                                                boolean superAdmin) {
        Equipment equipment = getRaw(id);
        if (request == null) {
            throw new IllegalArgumentException("请求体不能为空");
        }
        // 归属机构：超管可任意指定或清空；非超管强制保持本机构，不能把装备改到机构范围外。
        String orgCode = superAdmin ? trimToNull(request.getOrgCode()) : trimToNull(currentOrgCode);
        if (!superAdmin && orgCode == null) {
            throw new IllegalArgumentException("当前用户未绑定机构，不能编辑装备");
        }
        equipment.setOrgCode(orgCode);
        String requestedCode = trimToNull(request.getCode());
        if (requestedCode != null && !requestedCode.equals(equipment.getCode())) {
            if (repository.existsByCode(requestedCode, id)) {
                throw new IllegalArgumentException("装备编码已存在: " + requestedCode);
            }
            equipment.setCode(requestedCode);
        }
        equipment.setName(request.getName());
        equipment.setUiPageName(request.getUiPageName());
        applyLocation(equipment, request);
        equipment.setUpdateBy(subject);
        equipment.setUpdateTime(new Date());
        repository.save(equipment);
        replaceParts(equipment, request, orgPrefix);
        return detail(id);
    }

    @Transactional
    public void delete(String id) {
        getRaw(id);
        partRepository.deletePartsByEquipmentId(id);
        repository.deleteById(id);
    }

    /** 部件整体覆盖写：先清空装备下全部部件与成员，再按请求重建；partClassCode 必须属于装备类型。 */
    private void replaceParts(Equipment equipment, EquipmentDtos.EquipmentSaveRequest request, String orgPrefix) {
        partRepository.deletePartsByEquipmentId(equipment.getId());
        List<EquipmentDtos.EquipmentPartRequest> requests = request.getParts();
        if (requests == null) {
            return;
        }
        int seq = 0;
        for (EquipmentDtos.EquipmentPartRequest partRequest : requests) {
            if (partRequest == null) {
                continue;
            }
            EquipmentPartClass partClass = classService.requirePartClass(
                    equipment.getClassCode(), partRequest.getPartClassCode());
            EquipmentPart part = new EquipmentPart();
            part.setPartClassCode(partClass.getPartClassCode());
            part.setEquipmentClassCode(equipment.getClassCode());
            part.setEquipmentId(equipment.getId());
            part.setSeq(partRequest.getSeq() == null ? seq : partRequest.getSeq());
            part.setPartName(memberName(partRequest.getPartName(), partClass.getPartDefaultName(), null));
            partRepository.savePart(part);
            partRepository.replacePartSensors(part.getId(), partClass.getPartClassCode(),
                    mapSensors(partRequest.getSensors(), partClass, orgPrefix));
            partRepository.replacePartDevices(part.getId(), partClass.getPartClassCode(),
                    mapDevices(partRequest.getDevices(), partClass, orgPrefix));
            seq++;
        }
    }

    private List<EquipmentPartSensor> mapSensors(List<EquipmentDtos.PartMemberRequest> requests,
                                                 EquipmentPartClass partClass,
                                                 String orgPrefix) {
        Map<String, String> defaults = new HashMap<>();
        for (EquipmentPartClassSensor row : partRepository.findSpecSensorsByPartClassCode(partClass.getPartClassCode())) {
            if (row.getSensorClassType() != null && row.getSensorDefaultName() != null) {
                defaults.put(row.getSensorClassType().trim(), row.getSensorDefaultName());
            }
        }
        List<EquipmentPartSensor> rows = new ArrayList<>();
        if (requests == null) {
            return rows;
        }
        int seq = 0;
        for (EquipmentDtos.PartMemberRequest request : requests) {
            if (request == null) {
                continue;
            }
            Sensor source = findSensor(request);
            if (source == null) {
                throw new IllegalArgumentException("传感器不存在: " + memberKey(request.getSensorId(), request.getSensorCode()));
            }
            if (!visibleInOrg(source.getOrgCode(), orgPrefix)) {
                throw new IllegalArgumentException("传感器不在可见机构范围: " + source.getSensorCode());
            }
            String type = source.getSensorClassType();
            if (type == null || !defaults.containsKey(type.trim())) {
                throw new IllegalArgumentException("传感器类型与部件类型不匹配: " + source.getSensorCode());
            }
            EquipmentPartSensor row = new EquipmentPartSensor();
            row.setSensorId(source.getId());
            row.setSensorCode(source.getSensorCode());
            row.setSeq(request.getSeq() == null ? seq : request.getSeq());
            row.setSensorName(memberName(request.getName(), defaults.get(type.trim()), source.getSensorName()));
            rows.add(row);
            seq++;
        }
        return rows;
    }

    private List<EquipmentPartDevice> mapDevices(List<EquipmentDtos.PartMemberRequest> requests,
                                                 EquipmentPartClass partClass,
                                                 String orgPrefix) {
        Map<String, String> defaults = new HashMap<>();
        for (EquipmentPartClassDevice row : partRepository.findSpecDevicesByPartClassCode(partClass.getPartClassCode())) {
            if (row.getDeviceClassType() != null && row.getDeviceDefaultName() != null) {
                defaults.put(row.getDeviceClassType().trim(), row.getDeviceDefaultName());
            }
        }
        List<EquipmentPartDevice> rows = new ArrayList<>();
        if (requests == null) {
            return rows;
        }
        int seq = 0;
        for (EquipmentDtos.PartMemberRequest request : requests) {
            if (request == null) {
                continue;
            }
            DeviceCtrl source = findDevice(request);
            if (source == null) {
                throw new IllegalArgumentException("控制设备不存在: " + memberKey(request.getDeviceId(), request.getDeviceCode()));
            }
            if (!visibleInOrg(source.getOrgCode(), orgPrefix)) {
                throw new IllegalArgumentException("控制设备不在可见机构范围: " + source.getDeviceCode());
            }
            String type = source.getDeviceClassType();
            if (type == null || !defaults.containsKey(type.trim())) {
                throw new IllegalArgumentException("控制设备类型与部件类型不匹配: " + source.getDeviceCode());
            }
            EquipmentPartDevice row = new EquipmentPartDevice();
            row.setDeviceId(source.getId());
            row.setDeviceCode(source.getDeviceCode());
            row.setSeq(request.getSeq() == null ? seq : request.getSeq());
            row.setDeviceName(memberName(request.getName(), defaults.get(type.trim()), source.getDeviceName()));
            rows.add(row);
            seq++;
        }
        return rows;
    }

    private Sensor findSensor(EquipmentDtos.PartMemberRequest request) {
        if (request.getSensorId() != null && !request.getSensorId().isBlank()) {
            return sensorService.get(request.getSensorId()).orElse(null);
        }
        if (request.getSensorCode() != null && !request.getSensorCode().isBlank()) {
            return sensorService.getBySensorCode(request.getSensorCode()).orElse(null);
        }
        return null;
    }

    private DeviceCtrl findDevice(EquipmentDtos.PartMemberRequest request) {
        if (request.getDeviceId() != null && !request.getDeviceId().isBlank()) {
            return deviceCtrlService.get(request.getDeviceId()).orElse(null);
        }
        if (request.getDeviceCode() != null && !request.getDeviceCode().isBlank()) {
            return deviceCtrlService.getByDeviceCode(request.getDeviceCode()).orElse(null);
        }
        return null;
    }

    private boolean visibleInOrg(String entityOrgCode, String orgPrefix) {
        if (orgPrefix == null) {
            return true;
        }
        if (orgPrefix.isBlank()) {
            return false;
        }
        return entityOrgCode != null && entityOrgCode.startsWith(orgPrefix.trim());
    }

    private String memberName(String requested, String defaultName, String sourceName) {
        if (requested != null && !requested.isBlank()) {
            return requested;
        }
        if (defaultName != null && !defaultName.isBlank()) {
            return defaultName;
        }
        return sourceName;
    }

    private String memberKey(String id, String code) {
        if (id != null && !id.isBlank()) {
            return id;
        }
        return code == null ? "" : code;
    }

    private String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    /** 归一化经纬度：空白 → null（未设置）；非数字或超范围 → 拒绝，避免坏坐标进入地图。 */
    private String normalizeCoordinate(String value, String field, double min, double max) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            return null;
        }
        double parsed;
        try {
            parsed = Double.parseDouble(trimmed);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(field + " 非法: " + trimmed);
        }
        if (parsed < min || parsed > max) {
            throw new IllegalArgumentException(field + " 超出范围: " + trimmed);
        }
        return trimmed;
    }

    /** 应用地图选点与地址到装备；坐标成对出现，缺一视为未设置。 */
    private void applyLocation(Equipment equipment, EquipmentDtos.EquipmentSaveRequest request) {
        String longitude = normalizeCoordinate(request.getLongitude(), "经度", -180, 180);
        String latitude = normalizeCoordinate(request.getLatitude(), "纬度", -90, 90);
        if ((longitude == null) != (latitude == null)) {
            throw new IllegalArgumentException("经纬度必须同时设置");
        }
        equipment.setLongitude(longitude);
        equipment.setLatitude(latitude);
        equipment.setAddress(trimToNull(request.getAddress()));
    }

    /** 参考 ProductionService.generateCode：前缀 + 当日流水，调用方 synchronized。 */
    public synchronized String generateCode() {
        String prefix = "EQ" + LocalDate.now().format(DAY);
        String maxCode = repository.maxCodeByPrefix(prefix);
        int max = 0;
        if (maxCode != null && maxCode.length() > prefix.length()) {
            try {
                max = Integer.parseInt(maxCode.substring(prefix.length()));
            } catch (NumberFormatException ignored) {
                // 非本规则生成的编码跳过
            }
        }
        return prefix + String.format("%03d", max + 1);
    }
}
