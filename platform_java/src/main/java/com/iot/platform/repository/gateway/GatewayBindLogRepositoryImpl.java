package com.iot.platform.repository.gateway;

import com.iot.platform.mapper.GatewayBindLogMapper;
import com.iot.platform.model.GatewayBindLog;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.UUID;

@Repository
public class GatewayBindLogRepositoryImpl implements GatewayBindLogRepository {

    private final GatewayBindLogMapper mapper;

    public GatewayBindLogRepositoryImpl(GatewayBindLogMapper mapper) { this.mapper = mapper; }

    @Override
    public GatewayBindLog save(GatewayBindLog log) {
        if (log.getId() == null || log.getId().isEmpty()) log.setId(UUID.randomUUID().toString());
        if (log.getCreatedAt() == null) log.setCreatedAt(new Date());
        if (log.getAction() == null || log.getAction().isEmpty()) log.setAction(GatewayBindLog.ACTION_BIND);
        mapper.insert(log);
        return log;
    }
}
