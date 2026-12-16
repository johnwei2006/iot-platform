package com.iot.platform.repository.equipment;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.mapper.EquipmentClassDeviceMapper;
import com.iot.platform.mapper.EquipmentClassMapper;
import com.iot.platform.mapper.EquipmentClassSensorMapper;
import com.iot.platform.mapper.EquipmentMapper;
import com.iot.platform.model.Equipment;
import com.iot.platform.model.EquipmentClass;
import com.iot.platform.model.EquipmentClassDevice;
import com.iot.platform.model.EquipmentClassSensor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 装备类型仓储实现；子表按类型整体覆盖写入。 */
@Repository
public class EquipmentClassRepositoryImpl implements EquipmentClassRepository {

    @Autowired
    private EquipmentClassMapper mapper;
    @Autowired
    private EquipmentClassSensorMapper sensorMapper;
    @Autowired
    private EquipmentClassDeviceMapper deviceMapper;
    @Autowired
    private EquipmentMapper equipmentMapper;

    @Override
    public List<EquipmentClass> findAll() {
        return mapper.selectList(Wrappers.<EquipmentClass>lambdaQuery()
                .orderByAsc(EquipmentClass::getCode));
    }

    @Override
    public Optional<EquipmentClass> findByCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(mapper.selectOne(Wrappers.<EquipmentClass>lambdaQuery()
                .eq(EquipmentClass::getCode, code.trim())));
    }

    @Override
    public Optional<EquipmentClass> findById(String id) {
        return Optional.ofNullable(mapper.selectById(id));
    }

    @Override
    public boolean existsByCode(String code, String excludeId) {
        boolean excluded = excludeId != null && !excludeId.isBlank();
        return mapper.selectCount(Wrappers.<EquipmentClass>lambdaQuery()
                .eq(EquipmentClass::getCode, code)
                .ne(excluded, EquipmentClass::getId, excludeId)) > 0;
    }

    @Override
    public int countByClassCode(String classCode) {
        Long count = equipmentMapper.selectCount(Wrappers.<Equipment>lambdaQuery()
                .eq(Equipment::getClassCode, classCode));
        return count == null ? 0 : count.intValue();
    }

    @Override
    public EquipmentClass save(EquipmentClass equipmentClass) {
        if (equipmentClass.getId() == null || equipmentClass.getId().isEmpty()) {
            equipmentClass.setId(UUID.randomUUID().toString());
        }
        if (mapper.selectById(equipmentClass.getId()) == null) {
            mapper.insert(equipmentClass);
        } else {
            mapper.updateById(equipmentClass);
        }
        return equipmentClass;
    }

    @Override
    public void deleteByCode(String code) {
        mapper.delete(Wrappers.<EquipmentClass>lambdaQuery().eq(EquipmentClass::getCode, code));
    }

    @Override
    public List<EquipmentClassSensor> findSensorsByClassCode(String classCode) {
        return sensorMapper.selectList(Wrappers.<EquipmentClassSensor>lambdaQuery()
                .eq(EquipmentClassSensor::getClassCode, classCode)
                .orderByAsc(EquipmentClassSensor::getSeq));
    }

    @Override
    public List<EquipmentClassDevice> findDevicesByClassCode(String classCode) {
        return deviceMapper.selectList(Wrappers.<EquipmentClassDevice>lambdaQuery()
                .eq(EquipmentClassDevice::getClassCode, classCode)
                .orderByAsc(EquipmentClassDevice::getSeq));
    }

    @Override
    public Map<String, Integer> countSensorRulesByClassCode() {
        return countByClassCode(sensorMapper.selectMaps(new QueryWrapper<EquipmentClassSensor>()
                .select("class_code AS groupKey", "COUNT(*) AS cnt")
                .groupBy("class_code")));
    }

    @Override
    public Map<String, Integer> countDeviceRulesByClassCode() {
        return countByClassCode(deviceMapper.selectMaps(new QueryWrapper<EquipmentClassDevice>()
                .select("class_code AS groupKey", "COUNT(*) AS cnt")
                .groupBy("class_code")));
    }

    private Map<String, Integer> countByClassCode(List<Map<String, Object>> rows) {
        Map<String, Integer> result = new HashMap<>();
        for (Map<String, Object> row : rows) {
            Object key = row.get("groupKey");
            Object count = row.get("cnt");
            if (key == null || count == null) {
                continue;
            }
            result.put(String.valueOf(key), ((Number) count).intValue());
        }
        return result;
    }

    @Override
    @Transactional
    public void replaceSensors(String classCode, List<EquipmentClassSensor> rows) {
        sensorMapper.delete(Wrappers.<EquipmentClassSensor>lambdaQuery()
                .eq(EquipmentClassSensor::getClassCode, classCode));
        if (rows == null) {
            return;
        }
        for (EquipmentClassSensor row : rows) {
            if (row.getId() == null || row.getId().isEmpty()) {
                row.setId(UUID.randomUUID().toString());
            }
            row.setClassCode(classCode);
            if (row.getSeq() == null) {
                row.setSeq(0);
            }
            sensorMapper.insert(row);
        }
    }

    @Override
    @Transactional
    public void replaceDevices(String classCode, List<EquipmentClassDevice> rows) {
        deviceMapper.delete(Wrappers.<EquipmentClassDevice>lambdaQuery()
                .eq(EquipmentClassDevice::getClassCode, classCode));
        if (rows == null) {
            return;
        }
        for (EquipmentClassDevice row : rows) {
            if (row.getId() == null || row.getId().isEmpty()) {
                row.setId(UUID.randomUUID().toString());
            }
            row.setClassCode(classCode);
            if (row.getSeq() == null) {
                row.setSeq(0);
            }
            deviceMapper.insert(row);
        }
    }
}
