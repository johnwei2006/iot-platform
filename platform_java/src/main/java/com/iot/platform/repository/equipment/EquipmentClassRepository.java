package com.iot.platform.repository.equipment;

import com.iot.platform.model.EquipmentClass;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 装备类型字典的数据访问；规格已下沉到部件类型，由 EquipmentPartRepository 维护。 */
public interface EquipmentClassRepository {

    List<EquipmentClass> findAll();

    Optional<EquipmentClass> findByCode(String code);

    Optional<EquipmentClass> findById(String id);

    boolean existsByCode(String code, String excludeId);

    int countByClassCode(String classCode);

    EquipmentClass save(EquipmentClass equipmentClass);

    void deleteByCode(String code);

    /** 按装备类型统计部件类型数量，用于列表展示。 */
    Map<String, Integer> countPartClassesByClassCode();
}
