package com.iot.platform.repository.gateway;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.mapper.GatewayOnlineLogMapper;
import com.iot.platform.model.GatewayOnlineLog;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.UUID;

@Repository
public class GatewayOnlineLogRepositoryImpl implements GatewayOnlineLogRepository {

    private final GatewayOnlineLogMapper mapper;

    public GatewayOnlineLogRepositoryImpl(GatewayOnlineLogMapper mapper) { this.mapper = mapper; }

    @Override
    public List<GatewayOnlineLog> findAll(Wrapper<GatewayOnlineLog> wrapper) { return mapper.selectList(wrapper); }

    @Override
    public long count(Wrapper<GatewayOnlineLog> wrapper) { return mapper.selectCount(wrapper); }

    @Override
    public GatewayOnlineLog save(GatewayOnlineLog log) {
        if (log.getId() == null || log.getId().isEmpty()) log.setId(UUID.randomUUID().toString());
        if (log.getCreatedAt() == null) log.setCreatedAt(new Date());
        if (mapper.selectById(log.getId()) == null) mapper.insert(log); else mapper.updateById(log);
        return log;
    }
}
