package com.iot.platform.repository.device;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.iot.platform.mapper.DeviceConfigMapper;
import com.iot.platform.model.DeviceConfig;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.UUID;

@Repository
public class DeviceConfigRepositoryImpl implements DeviceConfigRepository {

    private final DeviceConfigMapper mapper;

    public DeviceConfigRepositoryImpl(DeviceConfigMapper mapper) { this.mapper = mapper; }

    @Override
    public DeviceConfig findBy(String gatewayCode, String nodeId, int channel) {
        List<DeviceConfig> rows = mapper.selectList(Wrappers.<DeviceConfig>lambdaQuery()
                .eq(DeviceConfig::getGatewayCode, gatewayCode)
                .eq(DeviceConfig::getNodeId, nodeId)
                .eq(DeviceConfig::getChannel, channel)
                .last("LIMIT 1"));
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Override
    public DeviceConfig save(DeviceConfig config) {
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
