package com.iot.platform.repository.equipment;

import com.iot.platform.model.Equipment;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 装备实例的数据访问；部件与成员由 EquipmentPartRepository 维护。 */
public interface EquipmentRepository {

    List<Equipment> findAll();

    /** 按机构编码前缀查询；null/空串返回空列表，超管全量走 findAll。 */
    List<Equipment> findByOrgPrefix(String orgCode);

    Optional<Equipment> findById(String id);

    Optional<Equipment> findByCode(String code);

    boolean existsByCode(String code, String excludeId);

    String maxCodeByPrefix(String prefix);

    Equipment save(Equipment equipment);

    void deleteById(String id);

    /** 按装备 id 统计部件数量，用于列表展示，避免逐条查询。 */
    Map<String, Integer> countPartsByEquipmentIds();
}
