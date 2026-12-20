package com.iot.platform.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.mapper.AlarmMapper;
import com.iot.platform.model.Alarm;
import org.springframework.stereotype.Repository;

import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** 告警统一落在 sys_message；/api/alarms 通过此仓储保持原契约。 */
@Repository
public class AlarmRepositoryImpl implements AlarmRepository {

    private static final String TYPE_ALARM = "ALARM";
    private static final String SYSTEM_USER = "system";
    private static final String DEFAULT_TITLE = "告警";

    private final AlarmMapper mapper;

    public AlarmRepositoryImpl(AlarmMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public List<Alarm> findByStatus(String status) {
        if (!"OPEN".equals(status) && !"RESOLVED".equals(status)) {
            return findAll();
        }
        LambdaQueryWrapper<Alarm> query = alarmQuery();
        if ("OPEN".equals(status)) {
            query.isNull(Alarm::getResolvedAt);
        } else {
            query.isNotNull(Alarm::getResolvedAt);
        }
        return decorateList(mapper.selectList(query));
    }

    @Override
    public List<Alarm> findByDeviceIdOrderByCreatedAtDesc(String deviceId) {
        return decorateList(mapper.selectList(alarmQuery()
                .eq(Alarm::getDeviceId, deviceId)
                .orderByDesc(Alarm::getCreatedAt)));
    }

    @Override
    public List<Alarm> findAll() {
        return decorateList(mapper.selectList(alarmQuery()));
    }

    @Override
    public boolean existsOpen(String deviceId, String rule) {
        Long count = mapper.selectCount(alarmQuery()
                .eq(Alarm::getDeviceId, deviceId)
                .eq(Alarm::getRule, rule)
                .isNull(Alarm::getResolvedAt));
        return count != null && count > 0;
    }

    @Override
    public Optional<Alarm> findById(String id) {
        return Optional.ofNullable(decorate(mapper.selectOne(alarmQuery().eq(Alarm::getId, id))));
    }

    @Override
    public Alarm save(Alarm alarm) {
        if (alarm.getId() == null || alarm.getId().isEmpty()) {
            alarm.setId(UUID.randomUUID().toString());
        }
        if (alarm.getType() == null || alarm.getType().isEmpty()) {
            alarm.setType(TYPE_ALARM);
        }
        if (alarm.getUserId() == null || alarm.getUserId().isEmpty()) {
            alarm.setUserId(SYSTEM_USER);
        }
        if (alarm.getRefId() == null || alarm.getRefId().isEmpty()) {
            alarm.setRefId(alarm.getId());
        }
        if (alarm.getTitle() == null || alarm.getTitle().isEmpty()) {
            alarm.setTitle(DEFAULT_TITLE);
        }
        if (alarm.getCreatedAt() == null) {
            alarm.setCreatedAt(new Date());
        }
        Alarm existing = mapper.selectOne(alarmQuery().eq(Alarm::getId, alarm.getId()));
        if (existing == null) {
            mapper.insert(alarm);
        } else {
            mapper.updateById(alarm);
        }
        return decorate(alarm);
    }

    private LambdaQueryWrapper<Alarm> alarmQuery() {
        return Wrappers.<Alarm>lambdaQuery().eq(Alarm::getType, TYPE_ALARM);
    }

    private List<Alarm> decorateList(List<Alarm> alarms) {
        if (alarms == null) {
            return Collections.emptyList();
        }
        alarms.forEach(this::decorate);
        return alarms;
    }

    private Alarm decorate(Alarm alarm) {
        if (alarm != null) {
            alarm.setStatus(alarm.getResolvedAt() == null ? "OPEN" : "RESOLVED");
        }
        return alarm;
    }
}
