package com.iot.platform.repository.equipment;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.mapper.EquipmentDeviceMapper;
import com.iot.platform.mapper.EquipmentMapper;
import com.iot.platform.mapper.EquipmentSensorMapper;
import com.iot.platform.model.Equipment;
import com.iot.platform.model.EquipmentDevice;
import com.iot.platform.model.EquipmentSensor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 装备仓储实现；成员明细按装备整体覆盖写入。 */
@Repository
public class EquipmentRepositoryImpl implements EquipmentRepository {

    @Autowired
    private EquipmentMapper mapper;
    @Autowired
    private EquipmentSensorMapper sensorMapper;
    @Autowired
    private EquipmentDeviceMapper deviceMapper;

    @Override
    public List<Equipment> findAll() {
        return mapper.selectList(Wrappers.<Equipment>lambdaQuery()
                .orderByAsc(Equipment::getCode));
    }

    @Override
    public List<Equipment> findByOrgPrefix(String orgCode) {
        if (orgCode == null || orgCode.isBlank()) {
            return List.of();
        }
        return mapper.selectList(Wrappers.<Equipment>lambdaQuery()
                .likeRight(Equipment::getOrgCode, orgCode.trim()));
    }

    @Override
    public Optional<Equipment> findById(String id) {
        return Optional.ofNullable(mapper.selectById(id));
    }

    @Override
    public Optional<Equipment> findByCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(mapper.selectOne(Wrappers.<Equipment>lambdaQuery()
                .eq(Equipment::getCode, code.trim())));
    }

    @Override
    public boolean existsByCode(String code, String excludeId) {
        boolean excluded = excludeId != null && !excludeId.isBlank();
        return mapper.selectCount(Wrappers.<Equipment>lambdaQuery()
                .eq(Equipment::getCode, code)
                .ne(excluded, Equipment::getId, excludeId)) > 0;
    }

    @Override
    public String maxCodeByPrefix(String prefix) {
        if (prefix == null || prefix.isBlank()) {
            return null;
        }
        List<Equipment> rows = mapper.selectList(Wrappers.<Equipment>lambdaQuery()
                .likeRight(Equipment::getCode, prefix)
                .orderByDesc(Equipment::getCode)
                .last("LIMIT 1"));
        return rows.isEmpty() ? null : rows.get(0).getCode();
    }

    @Override
    public Equipment save(Equipment equipment) {
        if (equipment.getId() == null || equipment.getId().isEmpty()) {
            equipment.setId(UUID.randomUUID().toString());
        }
        if (mapper.selectById(equipment.getId()) == null) {
            mapper.insert(equipment);
        } else {
            mapper.updateById(equipment);
            // MyBatis-Plus updateById 忽略 null 字段；超管清空归属时需显式置 null。
            if (equipment.getOrgCode() == null) {
                mapper.update(null, Wrappers.<Equipment>lambdaUpdate()
                        .set(Equipment::getOrgCode, null)
                        .eq(Equipment::getId, equipment.getId()));
            }
            // 位置字段清空（地图取消选点 / 删除地址）时需显式置 null。
            boolean clearLng = equipment.getLongitude() == null;
            boolean clearLat = equipment.getLatitude() == null;
            boolean clearAddr = equipment.getAddress() == null;
            if (clearLng || clearLat || clearAddr) {
                LambdaUpdateWrapper<Equipment> update = Wrappers.<Equipment>lambdaUpdate()
                        .eq(Equipment::getId, equipment.getId());
                if (clearLng) update.set(Equipment::getLongitude, null);
                if (clearLat) update.set(Equipment::getLatitude, null);
                if (clearAddr) update.set(Equipment::getAddress, null);
                mapper.update(null, update);
            }
        }
        return equipment;
    }

    @Override
    @Transactional
    public void deleteById(String id) {
        deleteChildren(id);
        mapper.deleteById(id);
    }

    @Override
    public List<EquipmentSensor> findSensorsByEquipmentId(String equipmentId) {
        return sensorMapper.selectList(Wrappers.<EquipmentSensor>lambdaQuery()
                .eq(EquipmentSensor::getEquipmentId, equipmentId)
                .orderByAsc(EquipmentSensor::getSeq));
    }

    @Override
    public List<EquipmentDevice> findDevicesByEquipmentId(String equipmentId) {
        return deviceMapper.selectList(Wrappers.<EquipmentDevice>lambdaQuery()
                .eq(EquipmentDevice::getEquipmentId, equipmentId)
                .orderByAsc(EquipmentDevice::getSeq));
    }

    @Override
    public Map<String, Integer> countSensorsByEquipmentIds() {
        return countByEquipmentId(sensorMapper.selectMaps(new QueryWrapper<EquipmentSensor>()
                .select("equipment_id AS groupKey", "COUNT(*) AS cnt")
                .groupBy("equipment_id")));
    }

    @Override
    public Map<String, Integer> countDevicesByEquipmentIds() {
        return countByEquipmentId(deviceMapper.selectMaps(new QueryWrapper<EquipmentDevice>()
                .select("equipment_id AS groupKey", "COUNT(*) AS cnt")
                .groupBy("equipment_id")));
    }

    private Map<String, Integer> countByEquipmentId(List<Map<String, Object>> rows) {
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
    public void replaceSensors(String equipmentId, List<EquipmentSensor> rows) {
        sensorMapper.delete(Wrappers.<EquipmentSensor>lambdaQuery()
                .eq(EquipmentSensor::getEquipmentId, equipmentId));
        if (rows == null) {
            return;
        }
        for (EquipmentSensor row : rows) {
            if (row.getId() == null || row.getId().isEmpty()) {
                row.setId(UUID.randomUUID().toString());
            }
            row.setEquipmentId(equipmentId);
            if (row.getSeq() == null) {
                row.setSeq(0);
            }
            sensorMapper.insert(row);
        }
    }

    @Override
    @Transactional
    public void replaceDevices(String equipmentId, List<EquipmentDevice> rows) {
        deviceMapper.delete(Wrappers.<EquipmentDevice>lambdaQuery()
                .eq(EquipmentDevice::getEquipmentId, equipmentId));
        if (rows == null) {
            return;
        }
        for (EquipmentDevice row : rows) {
            if (row.getId() == null || row.getId().isEmpty()) {
                row.setId(UUID.randomUUID().toString());
            }
            row.setEquipmentId(equipmentId);
            if (row.getSeq() == null) {
                row.setSeq(0);
            }
            deviceMapper.insert(row);
        }
    }

    @Override
    public void deleteChildren(String equipmentId) {
        sensorMapper.delete(Wrappers.<EquipmentSensor>lambdaQuery()
                .eq(EquipmentSensor::getEquipmentId, equipmentId));
        deviceMapper.delete(Wrappers.<EquipmentDevice>lambdaQuery()
                .eq(EquipmentDevice::getEquipmentId, equipmentId));
    }
}
