package com.iot.platform.repository.equipment;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.mapper.EquipmentClassMapper;
import com.iot.platform.mapper.EquipmentMapper;
import com.iot.platform.mapper.EquipmentPartClassMapper;
import com.iot.platform.model.Equipment;
import com.iot.platform.model.EquipmentClass;
import com.iot.platform.model.EquipmentPartClass;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 装备类型仓储实现；规格维护已下沉到 EquipmentPartRepository。 */
@Repository
public class EquipmentClassRepositoryImpl implements EquipmentClassRepository {

    @Autowired
    private EquipmentClassMapper mapper;
    @Autowired
    private EquipmentMapper equipmentMapper;
    @Autowired
    private EquipmentPartClassMapper partClassMapper;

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
    public Map<String, Integer> countPartClassesByClassCode() {
        List<Map<String, Object>> rows = partClassMapper.selectMaps(new QueryWrapper<EquipmentPartClass>()
                .select("equipment_class_code AS groupKey", "COUNT(*) AS cnt")
                .groupBy("equipment_class_code"));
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
