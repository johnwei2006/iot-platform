package com.iot.platform.repository.sensor;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.iot.platform.model.Sensor;

import java.util.List;
import java.util.Optional;

/** 传感器数据访问接口。 */
public interface SensorRepository {

    Optional<Sensor> findBySensorCode(String sensorCode);

    List<Sensor> findByNodeCode(String nodeCode);

    List<Sensor> findAll();

    List<Sensor> findAll(Wrapper<Sensor> wrapper);

    /**
     * 按机构编码前缀查询（含下级机构，机构码 6-2-2 层级）。
     *
     * @param orgCode 机构码前缀；为空（null/空串）时返回空列表，避免 LIKE ''%' 退化为全量
     */
    List<Sensor> findByOrgCodePrefix(String orgCode);

    boolean existsByCode(String code, String excludeId);

    String maxCodeByPrefix(String prefix);

    Optional<Sensor> findById(String id);

    Sensor save(Sensor sensor);

    void deleteById(String id);
}
