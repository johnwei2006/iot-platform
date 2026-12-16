package com.iot.platform.repository.equipment;

import com.iot.platform.model.Equipment;
import com.iot.platform.model.EquipmentDevice;
import com.iot.platform.model.EquipmentSensor;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 装备实例及成员明细的数据访问。 */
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

    List<EquipmentSensor> findSensorsByEquipmentId(String equipmentId);

    List<EquipmentDevice> findDevicesByEquipmentId(String equipmentId);

    /** 按装备 id 统计成员数量，用于列表展示，避免逐条查询。 */
    Map<String, Integer> countSensorsByEquipmentIds();

    Map<String, Integer> countDevicesByEquipmentIds();

    void replaceSensors(String equipmentId, List<EquipmentSensor> rows);

    void replaceDevices(String equipmentId, List<EquipmentDevice> rows);

    void deleteChildren(String equipmentId);
}
