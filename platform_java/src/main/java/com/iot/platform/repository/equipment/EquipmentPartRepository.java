package com.iot.platform.repository.equipment;

import com.iot.platform.model.EquipmentPart;
import com.iot.platform.model.EquipmentPartClass;
import com.iot.platform.model.EquipmentPartClassDevice;
import com.iot.platform.model.EquipmentPartClassSensor;
import com.iot.platform.model.EquipmentPartDevice;
import com.iot.platform.model.EquipmentPartSensor;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 装备部件类型（含规格）与部件实例（含成员）的数据访问，均按整体覆盖写入。 */
public interface EquipmentPartRepository {

    // ---------- 部件类型与规格 ----------

    List<EquipmentPartClass> findPartClassesByEquipmentClass(String equipmentClassCode);

    Optional<EquipmentPartClass> findPartClassByCode(String partClassCode);

    boolean existsPartClassByCode(String partClassCode, String excludeId);

    EquipmentPartClass savePartClass(EquipmentPartClass partClass);

    /** 删除部件类型及其规格（调用方需自行校验未被装备实例引用）。 */
    void deletePartClassByCode(String partClassCode);

    /** 删除指定装备类型下的全部部件类型与规格（类型级联删除用）。 */
    void deletePartClassesByEquipmentClass(String equipmentClassCode);

    /** 按部件类型编码统计装备实例引用数，删除前校验用。 */
    int countPartsByPartClassCode(String partClassCode);

    Map<String, Integer> countSpecSensorsByPartClassCode();

    Map<String, Integer> countSpecDevicesByPartClassCode();

    List<EquipmentPartClassSensor> findSpecSensorsByPartClassCode(String partClassCode);

    List<EquipmentPartClassDevice> findSpecDevicesByPartClassCode(String partClassCode);

    void replaceSpecSensors(String partClassCode, List<EquipmentPartClassSensor> rows);

    void replaceSpecDevices(String partClassCode, List<EquipmentPartClassDevice> rows);

    // ---------- 部件实例与成员 ----------

    List<EquipmentPart> findPartsByEquipmentId(String equipmentId);

    Map<String, Integer> countPartsByEquipmentIds();

    EquipmentPart savePart(EquipmentPart part);

    /** 删除装备下全部部件实例与成员（装备删除/覆盖写用）。 */
    void deletePartsByEquipmentId(String equipmentId);

    List<EquipmentPartSensor> findSensorsByPartId(String partId);

    List<EquipmentPartDevice> findDevicesByPartId(String partId);

    Map<String, Integer> countSensorsByPartId();

    Map<String, Integer> countDevicesByPartId();

    void replacePartSensors(String partId, String partClassCode, List<EquipmentPartSensor> rows);

    void replacePartDevices(String partId, String partClassCode, List<EquipmentPartDevice> rows);
}
