package com.iot.platform.repository.equipment;

import com.iot.platform.model.EquipmentClass;
import com.iot.platform.model.EquipmentClassDevice;
import com.iot.platform.model.EquipmentClassSensor;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 装备类型字典及类型成员定义的数据访问。 */
public interface EquipmentClassRepository {

    List<EquipmentClass> findAll();

    Optional<EquipmentClass> findByCode(String code);

    Optional<EquipmentClass> findById(String id);

    boolean existsByCode(String code, String excludeId);

    int countByClassCode(String classCode);

    EquipmentClass save(EquipmentClass equipmentClass);

    void deleteByCode(String code);

    List<EquipmentClassSensor> findSensorsByClassCode(String classCode);

    List<EquipmentClassDevice> findDevicesByClassCode(String classCode);

    /** 按类型统计已定义的传感器/控制设备规格数量，用于列表展示。 */
    Map<String, Integer> countSensorRulesByClassCode();

    Map<String, Integer> countDeviceRulesByClassCode();

    void replaceSensors(String classCode, List<EquipmentClassSensor> rows);

    void replaceDevices(String classCode, List<EquipmentClassDevice> rows);
}
