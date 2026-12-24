package com.iot.platform.service.equipment;

import com.iot.platform.model.EquipmentClass;
import com.iot.platform.model.EquipmentPartClass;
import com.iot.platform.model.EquipmentPartClassDevice;
import com.iot.platform.model.EquipmentPartClassSensor;
import com.iot.platform.model.dto.EquipmentDtos;
import com.iot.platform.repository.equipment.EquipmentClassRepository;
import com.iot.platform.repository.equipment.EquipmentPartRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 装备类型字典：全局维护，代码 6 位唯一，创建后不可改；规格维护下沉到部件类型。 */
@Service
public class EquipmentClassService {

    private static final String CODE_PATTERN = "[A-Za-z0-9]{6}";
    private static final String PART_CODE_PATTERN = "[A-Za-z0-9]{2,8}";

    @Autowired
    private EquipmentClassRepository repository;
    @Autowired
    private EquipmentPartRepository partRepository;

    public List<EquipmentClass> list() {
        List<EquipmentClass> rows = repository.findAll();
        if (rows == null || rows.isEmpty()) {
            return rows;
        }
        Map<String, Integer> partCounts = repository.countPartClassesByClassCode();
        for (EquipmentClass row : rows) {
            row.setPartCount(partCounts.getOrDefault(row.getCode(), 0));
        }
        return rows;
    }

    public EquipmentDtos.EquipmentTypeDetail detail(String code) {
        EquipmentClass type = require(code);
        EquipmentDtos.EquipmentTypeDetail detail = new EquipmentDtos.EquipmentTypeDetail();
        detail.setType(type);
        detail.setParts(listPartClasses(type.getCode()));
        return detail;
    }

    @Transactional
    public EquipmentDtos.EquipmentTypeDetail create(EquipmentDtos.EquipmentTypeSaveRequest request, String subject) {
        String code = normalize(request == null ? null : request.getCode());
        if (repository.existsByCode(code, null)) {
            throw new IllegalArgumentException("equipment type code already exists: " + code);
        }
        EquipmentClass entity = new EquipmentClass();
        entity.setCode(code);
        if (request != null) {
            entity.setDefaultName(request.getDefaultName());
            entity.setUiPageName(request.getUiPageName());
            entity.setIcon(normalizeIcon(request.getIcon()));
        }
        entity.setCreateBy(subject);
        entity.setCreateTime(new Date());
        repository.save(entity);
        return detail(code);
    }

    @Transactional
    public EquipmentDtos.EquipmentTypeDetail update(String code, EquipmentDtos.EquipmentTypeSaveRequest request) {
        String current = normalize(code);
        require(current);
        if (request != null && request.getCode() != null && !request.getCode().isBlank()
                && !normalize(request.getCode()).equals(current)) {
            throw new IllegalArgumentException("装备类型编码创建后不可修改");
        }
        if (request != null) {
            EquipmentClass entity = require(current);
            entity.setDefaultName(request.getDefaultName());
            entity.setUiPageName(request.getUiPageName());
            entity.setIcon(normalizeIcon(request.getIcon()));
            repository.save(entity);
        }
        return detail(current);
    }

    @Transactional
    public void delete(String code) {
        String current = normalize(code);
        require(current);
        if (repository.countByClassCode(current) > 0) {
            throw new IllegalStateException("装备类型已被装备引用，不能删除");
        }
        partRepository.deletePartClassesByEquipmentClass(current);
        repository.deleteByCode(current);
    }

    // ---------- 部件类型 ----------

    public List<EquipmentPartClass> listPartClasses(String classCode) {
        List<EquipmentPartClass> rows = partRepository.findPartClassesByEquipmentClass(require(classCode).getCode());
        if (rows == null || rows.isEmpty()) {
            return rows;
        }
        Map<String, Integer> sensorCounts = partRepository.countSpecSensorsByPartClassCode();
        Map<String, Integer> deviceCounts = partRepository.countSpecDevicesByPartClassCode();
        for (EquipmentPartClass row : rows) {
            row.setSensorCount(sensorCounts.getOrDefault(row.getPartClassCode(), 0));
            row.setDeviceCount(deviceCounts.getOrDefault(row.getPartClassCode(), 0));
        }
        return rows;
    }

    public EquipmentDtos.PartClassDetail partClassDetail(String classCode, String partClassCode) {
        EquipmentPartClass partClass = requirePartClass(classCode, partClassCode);
        EquipmentDtos.PartClassDetail detail = new EquipmentDtos.PartClassDetail();
        detail.setPartClass(partClass);
        detail.setSensors(partRepository.findSpecSensorsByPartClassCode(partClass.getPartClassCode()));
        detail.setDevices(partRepository.findSpecDevicesByPartClassCode(partClass.getPartClassCode()));
        return detail;
    }

    /** 部件类型编辑器用的规格明细：{sensors, devices}。 */
    public Map<String, List<?>> partClassMembers(String classCode, String partClassCode) {
        EquipmentPartClass partClass = requirePartClass(classCode, partClassCode);
        return Map.of(
                "sensors", partRepository.findSpecSensorsByPartClassCode(partClass.getPartClassCode()),
                "devices", partRepository.findSpecDevicesByPartClassCode(partClass.getPartClassCode()));
    }

    @Transactional
    public EquipmentDtos.PartClassDetail createPartClass(String classCode,
                                                         EquipmentDtos.PartClassSaveRequest request,
                                                         String subject) {
        String ownerCode = require(classCode).getCode();
        String partCode = normalizePartCode(request == null ? null : request.getCode());
        if (partRepository.existsPartClassByCode(partCode, null)) {
            throw new IllegalArgumentException("部件类型编码已存在: " + partCode);
        }
        EquipmentPartClass entity = new EquipmentPartClass();
        entity.setEquipmentClassCode(ownerCode);
        entity.setPartClassCode(partCode);
        if (request != null) {
            entity.setSeq(request.getSeq() == null ? 0 : request.getSeq());
            entity.setPartDefaultName(request.getDefaultName());
        } else {
            entity.setSeq(0);
        }
        entity.setCreateBy(subject);
        entity.setCreateTime(new Date());
        partRepository.savePartClass(entity);
        replaceSpecs(partCode, request);
        return partClassDetail(ownerCode, partCode);
    }

    @Transactional
    public EquipmentDtos.PartClassDetail updatePartClass(String classCode,
                                                         String partClassCode,
                                                         EquipmentDtos.PartClassSaveRequest request) {
        EquipmentPartClass partClass = requirePartClass(classCode, partClassCode);
        String current = partClass.getPartClassCode();
        if (request != null && request.getCode() != null && !request.getCode().isBlank()
                && !normalizePartCode(request.getCode()).equals(current)) {
            throw new IllegalArgumentException("部件类型编码创建后不可修改");
        }
        if (request != null) {
            partClass.setSeq(request.getSeq() == null ? partClass.getSeq() : request.getSeq());
            partClass.setPartDefaultName(request.getDefaultName());
            partRepository.savePartClass(partClass);
            replaceSpecs(current, request);
        }
        return partClassDetail(classCode, current);
    }

    @Transactional
    public void deletePartClass(String classCode, String partClassCode) {
        EquipmentPartClass partClass = requirePartClass(classCode, partClassCode);
        if (partRepository.countPartsByPartClassCode(partClass.getPartClassCode()) > 0) {
            throw new IllegalStateException("部件类型已被装备使用，不能删除");
        }
        partRepository.deletePartClassByCode(partClass.getPartClassCode());
    }

    public EquipmentPartClass requirePartClass(String classCode, String partClassCode) {
        EquipmentClass type = require(classCode);
        String code = normalizePartCode(partClassCode);
        EquipmentPartClass partClass = partRepository.findPartClassByCode(code)
                .orElseThrow(() -> new IllegalArgumentException("部件类型不存在: " + code));
        if (!type.getCode().equals(partClass.getEquipmentClassCode())) {
            throw new IllegalArgumentException("部件类型不属于装备类型 " + type.getCode() + ": " + code);
        }
        return partClass;
    }

    private void replaceSpecs(String partClassCode, EquipmentDtos.PartClassSaveRequest request) {
        partRepository.replaceSpecSensors(partClassCode,
                toSpecSensors(partClassCode, request == null ? null : request.getSensors()));
        partRepository.replaceSpecDevices(partClassCode,
                toSpecDevices(partClassCode, request == null ? null : request.getDevices()));
    }

    private List<EquipmentPartClassSensor> toSpecSensors(String partClassCode,
                                                         List<EquipmentDtos.TypeMemberRequest> requests) {
        List<EquipmentPartClassSensor> rows = new ArrayList<>();
        if (requests == null) {
            return rows;
        }
        int seq = 0;
        for (EquipmentDtos.TypeMemberRequest request : requests) {
            if (request == null || request.getSensorClassType() == null || request.getSensorClassType().isBlank()) {
                continue;
            }
            EquipmentPartClassSensor row = new EquipmentPartClassSensor();
            row.setPartClassCode(partClassCode);
            row.setSeq(request.getSeq() == null ? seq : request.getSeq());
            row.setSensorClassType(request.getSensorClassType().trim());
            row.setSensorDefaultName(request.getDefaultName());
            rows.add(row);
            seq++;
        }
        return rows;
    }

    private List<EquipmentPartClassDevice> toSpecDevices(String partClassCode,
                                                         List<EquipmentDtos.TypeMemberRequest> requests) {
        List<EquipmentPartClassDevice> rows = new ArrayList<>();
        if (requests == null) {
            return rows;
        }
        int seq = 0;
        for (EquipmentDtos.TypeMemberRequest request : requests) {
            if (request == null || request.getDeviceClassType() == null || request.getDeviceClassType().isBlank()) {
                continue;
            }
            EquipmentPartClassDevice row = new EquipmentPartClassDevice();
            row.setPartClassCode(partClassCode);
            row.setSeq(request.getSeq() == null ? seq : request.getSeq());
            row.setDeviceClassType(request.getDeviceClassType().trim());
            row.setDeviceDefaultName(request.getDefaultName());
            rows.add(row);
            seq++;
        }
        return rows;
    }

    // ---------- 编码归一化 ----------

    public EquipmentClass require(String code) {
        String current = normalize(code);
        return repository.findByCode(current)
                .orElseThrow(() -> new IllegalArgumentException("equipment type not found: " + current));
    }

    private String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("装备类型编码不能为空");
        }
        String code = raw.trim().toUpperCase(Locale.ROOT);
        if (!code.matches(CODE_PATTERN)) {
            throw new IllegalArgumentException("装备类型编码必须为 6 位字母或数字");
        }
        return code;
    }

    private String normalizePartCode(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("部件类型编码不能为空");
        }
        String code = raw.trim().toUpperCase(Locale.ROOT);
        if (!code.matches(PART_CODE_PATTERN)) {
            throw new IllegalArgumentException("部件类型编码必须为 2-8 位字母或数字");
        }
        return code;
    }

    private String normalizeIcon(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim();
    }
}
