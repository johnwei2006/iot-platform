package com.iot.platform.repository;

import com.iot.platform.model.Alarm;

import java.util.List;
import java.util.Optional;

/** 告警数据访问接口（MyBatis-Plus 适配器实现）。 */
public interface AlarmRepository {

    List<Alarm> findByStatus(String status);

    List<Alarm> findByDeviceIdOrderByCreatedAtDesc(String deviceId);

    List<Alarm> findAll();

    /** 是否存在指定设备+规则的未恢复告警（COUNT 查询，避免全表加载）。 */
    boolean existsOpen(String deviceId, String rule);

    Optional<Alarm> findById(String id);

    Alarm save(Alarm alarm);
}
