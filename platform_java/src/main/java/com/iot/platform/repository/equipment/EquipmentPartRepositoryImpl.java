package com.iot.platform.repository.equipment;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.mapper.EquipmentPartClassDeviceMapper;
import com.iot.platform.mapper.EquipmentPartClassMapper;
import com.iot.platform.mapper.EquipmentPartClassSensorMapper;
import com.iot.platform.mapper.EquipmentPartDeviceMapper;
import com.iot.platform.mapper.EquipmentPartMapper;
import com.iot.platform.mapper.EquipmentPartSensorMapper;
import com.iot.platform.model.EquipmentPart;
import com.iot.platform.model.EquipmentPartClass;
import com.iot.platform.model.EquipmentPartClassDevice;
import com.iot.platform.model.EquipmentPartClassSensor;
import com.iot.platform.model.EquipmentPartDevice;
import com.iot.platform.model.EquipmentPartSensor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 部件类型/规格与部件实例/成员仓储实现；子表均按父编码/父 id 整体覆盖写入。 */
@Repository
public class EquipmentPartRepositoryImpl implements EquipmentPartRepository {

    @Autowired
    private EquipmentPartClassMapper partClassMapper;
    @Autowired
    private EquipmentPartClassSensorMapper specSensorMapper;
    @Autowired
    private EquipmentPartClassDeviceMapper specDeviceMapper;
    @Autowired
    private EquipmentPartMapper partMapper;
    @Autowired
    private EquipmentPartSensorMapper sensorMapper;
    @Autowired
    private EquipmentPartDeviceMapper deviceMapper;

    // ---------- 部件类型与规格 ----------

    @Override
    public List<EquipmentPartClass> findPartClassesByEquipmentClass(String equipmentClassCode) {
        return partClassMapper.selectList(Wrappers.<EquipmentPartClass>lambdaQuery()
                .eq(EquipmentPartClass::getEquipmentClassCode, equipmentClassCode)
                .orderByAsc(EquipmentPartClass::getSeq)
                .orderByAsc(EquipmentPartClass::getPartClassCode));
    }

    @Override
    public Optional<EquipmentPartClass> findPartClassByCode(String partClassCode) {
        if (partClassCode == null || partClassCode.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(partClassMapper.selectOne(Wrappers.<EquipmentPartClass>lambdaQuery()
                .eq(EquipmentPartClass::getPartClassCode, partClassCode.trim())));
    }

    @Override
    public boolean existsPartClassByCode(String partClassCode, String excludeId) {
        boolean excluded = excludeId != null && !excludeId.isBlank();
        return partClassMapper.selectCount(Wrappers.<EquipmentPartClass>lambdaQuery()
                .eq(EquipmentPartClass::getPartClassCode, partClassCode)
                .ne(excluded, EquipmentPartClass::getId, excludeId)) > 0;
    }

    @Override
    public EquipmentPartClass savePartClass(EquipmentPartClass partClass) {
        if (partClass.getId() == null || partClass.getId().isEmpty()) {
            partClass.setId(UUID.randomUUID().toString());
        }
        if (partClassMapper.selectById(partClass.getId()) == null) {
            partClassMapper.insert(partClass);
        } else {
            partClassMapper.updateById(partClass);
        }
        return partClass;
    }

    @Override
    @Transactional
    public void deletePartClassByCode(String partClassCode) {
        specSensorMapper.delete(Wrappers.<EquipmentPartClassSensor>lambdaQuery()
                .eq(EquipmentPartClassSensor::getPartClassCode, partClassCode));
        specDeviceMapper.delete(Wrappers.<EquipmentPartClassDevice>lambdaQuery()
                .eq(EquipmentPartClassDevice::getPartClassCode, partClassCode));
        partClassMapper.delete(Wrappers.<EquipmentPartClass>lambdaQuery()
                .eq(EquipmentPartClass::getPartClassCode, partClassCode));
    }

    @Override
    @Transactional
    public void deletePartClassesByEquipmentClass(String equipmentClassCode) {
        List<EquipmentPartClass> rows = findPartClassesByEquipmentClass(equipmentClassCode);
        for (EquipmentPartClass row : rows) {
            deletePartClassByCode(row.getPartClassCode());
        }
    }

    @Override
    public int countPartsByPartClassCode(String partClassCode) {
        Long count = partMapper.selectCount(Wrappers.<EquipmentPart>lambdaQuery()
                .eq(EquipmentPart::getPartClassCode, partClassCode));
        return count == null ? 0 : count.intValue();
    }

    @Override
    public Map<String, Integer> countSpecSensorsByPartClassCode() {
        return countByKey(specSensorMapper.selectMaps(new QueryWrapper<EquipmentPartClassSensor>()
                .select("part_class_code AS groupKey", "COUNT(*) AS cnt")
                .groupBy("part_class_code")));
    }

    @Override
    public Map<String, Integer> countSpecDevicesByPartClassCode() {
        return countByKey(specDeviceMapper.selectMaps(new QueryWrapper<EquipmentPartClassDevice>()
                .select("part_class_code AS groupKey", "COUNT(*) AS cnt")
                .groupBy("part_class_code")));
    }

    @Override
    public List<EquipmentPartClassSensor> findSpecSensorsByPartClassCode(String partClassCode) {
        return specSensorMapper.selectList(Wrappers.<EquipmentPartClassSensor>lambdaQuery()
                .eq(EquipmentPartClassSensor::getPartClassCode, partClassCode)
                .orderByAsc(EquipmentPartClassSensor::getSeq));
    }

    @Override
    public List<EquipmentPartClassDevice> findSpecDevicesByPartClassCode(String partClassCode) {
        return specDeviceMapper.selectList(Wrappers.<EquipmentPartClassDevice>lambdaQuery()
                .eq(EquipmentPartClassDevice::getPartClassCode, partClassCode)
                .orderByAsc(EquipmentPartClassDevice::getSeq));
    }

    @Override
    @Transactional
    public void replaceSpecSensors(String partClassCode, List<EquipmentPartClassSensor> rows) {
        specSensorMapper.delete(Wrappers.<EquipmentPartClassSensor>lambdaQuery()
                .eq(EquipmentPartClassSensor::getPartClassCode, partClassCode));
        if (rows == null) {
            return;
        }
        for (EquipmentPartClassSensor row : rows) {
            if (row.getId() == null || row.getId().isEmpty()) {
                row.setId(UUID.randomUUID().toString());
            }
            row.setPartClassCode(partClassCode);
            if (row.getSeq() == null) {
                row.setSeq(0);
            }
            specSensorMapper.insert(row);
        }
    }

    @Override
    @Transactional
    public void replaceSpecDevices(String partClassCode, List<EquipmentPartClassDevice> rows) {
        specDeviceMapper.delete(Wrappers.<EquipmentPartClassDevice>lambdaQuery()
                .eq(EquipmentPartClassDevice::getPartClassCode, partClassCode));
        if (rows == null) {
            return;
        }
        for (EquipmentPartClassDevice row : rows) {
            if (row.getId() == null || row.getId().isEmpty()) {
                row.setId(UUID.randomUUID().toString());
            }
            row.setPartClassCode(partClassCode);
            if (row.getSeq() == null) {
                row.setSeq(0);
            }
            specDeviceMapper.insert(row);
        }
    }

    // ---------- 部件实例与成员 ----------

    @Override
    public List<EquipmentPart> findPartsByEquipmentId(String equipmentId) {
        return partMapper.selectList(Wrappers.<EquipmentPart>lambdaQuery()
                .eq(EquipmentPart::getEquipmentId, equipmentId)
                .orderByAsc(EquipmentPart::getSeq)
                .orderByAsc(EquipmentPart::getId));
    }

    @Override
    public Map<String, Integer> countPartsByEquipmentIds() {
        return countByKey(partMapper.selectMaps(new QueryWrapper<EquipmentPart>()
                .select("equipment_id AS groupKey", "COUNT(*) AS cnt")
                .groupBy("equipment_id")));
    }

    @Override
    public EquipmentPart savePart(EquipmentPart part) {
        if (part.getId() == null || part.getId().isEmpty()) {
            part.setId(UUID.randomUUID().toString());
        }
        if (partMapper.selectById(part.getId()) == null) {
            partMapper.insert(part);
        } else {
            partMapper.updateById(part);
        }
        return part;
    }

    @Override
    @Transactional
    public void deletePartsByEquipmentId(String equipmentId) {
        List<EquipmentPart> parts = findPartsByEquipmentId(equipmentId);
        for (EquipmentPart part : parts) {
            sensorMapper.delete(Wrappers.<EquipmentPartSensor>lambdaQuery()
                    .eq(EquipmentPartSensor::getPartId, part.getId()));
            deviceMapper.delete(Wrappers.<EquipmentPartDevice>lambdaQuery()
                    .eq(EquipmentPartDevice::getPartId, part.getId()));
        }
        partMapper.delete(Wrappers.<EquipmentPart>lambdaQuery()
                .eq(EquipmentPart::getEquipmentId, equipmentId));
    }

    @Override
    public List<EquipmentPartSensor> findSensorsByPartId(String partId) {
        return sensorMapper.selectList(Wrappers.<EquipmentPartSensor>lambdaQuery()
                .eq(EquipmentPartSensor::getPartId, partId)
                .orderByAsc(EquipmentPartSensor::getSeq));
    }

    @Override
    public List<EquipmentPartDevice> findDevicesByPartId(String partId) {
        return deviceMapper.selectList(Wrappers.<EquipmentPartDevice>lambdaQuery()
                .eq(EquipmentPartDevice::getPartId, partId)
                .orderByAsc(EquipmentPartDevice::getSeq));
    }

    @Override
    public Map<String, Integer> countSensorsByPartId() {
        return countByKey(sensorMapper.selectMaps(new QueryWrapper<EquipmentPartSensor>()
                .select("part_id AS groupKey", "COUNT(*) AS cnt")
                .groupBy("part_id")));
    }

    @Override
    public Map<String, Integer> countDevicesByPartId() {
        return countByKey(deviceMapper.selectMaps(new QueryWrapper<EquipmentPartDevice>()
                .select("part_id AS groupKey", "COUNT(*) AS cnt")
                .groupBy("part_id")));
    }

    @Override
    @Transactional
    public void replacePartSensors(String partId, String partClassCode, List<EquipmentPartSensor> rows) {
        sensorMapper.delete(Wrappers.<EquipmentPartSensor>lambdaQuery()
                .eq(EquipmentPartSensor::getPartId, partId));
        if (rows == null) {
            return;
        }
        for (EquipmentPartSensor row : rows) {
            if (row.getId() == null || row.getId().isEmpty()) {
                row.setId(UUID.randomUUID().toString());
            }
            row.setPartId(partId);
            row.setPartClassCode(partClassCode);
            if (row.getSeq() == null) {
                row.setSeq(0);
            }
            sensorMapper.insert(row);
        }
    }

    @Override
    @Transactional
    public void replacePartDevices(String partId, String partClassCode, List<EquipmentPartDevice> rows) {
        deviceMapper.delete(Wrappers.<EquipmentPartDevice>lambdaQuery()
                .eq(EquipmentPartDevice::getPartId, partId));
        if (rows == null) {
            return;
        }
        for (EquipmentPartDevice row : rows) {
            if (row.getId() == null || row.getId().isEmpty()) {
                row.setId(UUID.randomUUID().toString());
            }
            row.setPartId(partId);
            row.setPartClassCode(partClassCode);
            if (row.getSeq() == null) {
                row.setSeq(0);
            }
            deviceMapper.insert(row);
        }
    }

    private Map<String, Integer> countByKey(List<Map<String, Object>> rows) {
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
}
