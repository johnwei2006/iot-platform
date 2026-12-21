package com.iot.platform.repository.sensor;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.mapper.SensorConfigMapper;
import com.iot.platform.model.SensorConfig;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.UUID;

@Repository
public class SensorConfigRepositoryImpl implements SensorConfigRepository {

    private final SensorConfigMapper mapper;

    public SensorConfigRepositoryImpl(SensorConfigMapper mapper) { this.mapper = mapper; }

    @Override
    public SensorConfig findBy(String gatewayCode, String nodeId, int channel) {
        List<SensorConfig> rows = mapper.selectList(Wrappers.<SensorConfig>lambdaQuery()
                .eq(SensorConfig::getGatewayCode, gatewayCode)
                .eq(SensorConfig::getNodeId, nodeId)
                .eq(SensorConfig::getChannel, channel)
                .last("LIMIT 1"));
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Override
    public SensorConfig save(SensorConfig config) {
        if (config.getId() == null || config.getId().isEmpty()) {
            config.setId(UUID.randomUUID().toString());
        }
        if (config.getCreatedAt() == null) {
            config.setCreatedAt(new Date());
        }
        config.setUpdatedAt(new Date());
        if (mapper.selectById(config.getId()) == null) {
            mapper.insert(config);
        } else {
            mapper.updateById(config);
        }
        return config;
    }
}
