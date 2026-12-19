package com.iot.platform.service.equipment;

import com.iot.platform.model.EquipmentClass;
import com.iot.platform.model.EquipmentClassDevice;
import com.iot.platform.model.EquipmentClassSensor;
import com.iot.platform.model.dto.EquipmentDtos;
import com.iot.platform.repository.equipment.EquipmentClassRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 装备类型字典：全局维护，代码 6 位唯一，创建后不可改。 */
@Service
public class EquipmentClassService {

    private static final String CODE_PATTERN = "[A-Za-z0-9]{6}";

    @Autowired
    private EquipmentClassRepository repository;

    public List<EquipmentClass> list() {
        List<EquipmentClass> rows = repository.findAll();
        if (rows == null || rows.isEmpty()) {
            return rows;
        }
        Map<String, Integer> sensorCounts = repository.countSensorRulesByClassCode();
        Map<String, Integer> deviceCounts = repository.countDeviceRulesByClassCode();
        for (EquipmentClass row : rows) {
            row.setSensorCount(sensorCounts.getOrDefault(row.getCode(), 0));
            row.setDeviceCount(deviceCounts.getOrDefault(row.getCode(), 0));
        }
        return rows;
    }

    public EquipmentDtos.EquipmentTypeDetail detail(String code) {
        EquipmentClass type = require(code);
        EquipmentDtos.EquipmentTypeDetail detail = new EquipmentDtos.EquipmentTypeDetail();
        detail.setType(type);
        detail.setSensors(repository.findSensorsByClassCode(type.getCode()));
        detail.setDevices(repository.findDevicesByClassCode(type.getCode()));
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
        repository.replaceSensors(code, toSensors(code, request == null ? null : request.getSensors()));
        repository.replaceDevices(code, toDevices(code, request == null ? null : request.getDevices()));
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
            repository.replaceSensors(current, toSensors(current, request.getSensors()));
            repository.replaceDevices(current, toDevices(current, request.getDevices()));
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
        repository.replaceSensors(current, List.of());
        repository.replaceDevices(current, List.of());
        repository.deleteByCode(current);
    }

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

    private String normalizeIcon(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim();
    }

    private List<EquipmentClassSensor> toSensors(String code, List<EquipmentDtos.TypeMemberRequest> requests) {
        List<EquipmentClassSensor> rows = new ArrayList<>();
        if (requests == null) {
            return rows;
        }
        int seq = 0;
        for (EquipmentDtos.TypeMemberRequest request : requests) {
            if (request == null || request.getSensorClassType() == null || request.getSensorClassType().isBlank()) {
                continue;
            }
            EquipmentClassSensor row = new EquipmentClassSensor();
            row.setClassCode(code);
            row.setSeq(request.getSeq() == null ? seq : request.getSeq());
            row.setSensorClassType(request.getSensorClassType().trim());
            row.setDefaultName(request.getDefaultName());
            rows.add(row);
            seq++;
        }
        return rows;
    }

    private List<EquipmentClassDevice> toDevices(String code, List<EquipmentDtos.TypeMemberRequest> requests) {
        List<EquipmentClassDevice> rows = new ArrayList<>();
        if (requests == null) {
            return rows;
        }
        int seq = 0;
        for (EquipmentDtos.TypeMemberRequest request : requests) {
            if (request == null || request.getDeviceClassType() == null || request.getDeviceClassType().isBlank()) {
                continue;
            }
            EquipmentClassDevice row = new EquipmentClassDevice();
            row.setClassCode(code);
            row.setSeq(request.getSeq() == null ? seq : request.getSeq());
            row.setDeviceClassType(request.getDeviceClassType().trim());
            row.setDefaultName(request.getDefaultName());
            rows.add(row);
            seq++;
        }
        return rows;
    }
}
