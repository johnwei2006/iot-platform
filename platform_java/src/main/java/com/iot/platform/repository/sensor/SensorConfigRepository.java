package com.iot.platform.repository.sensor;

import com.iot.platform.model.SensorConfig;

/** 传感器配置当前态数据访问。 */
public interface SensorConfigRepository {

    SensorConfig findBy(String gatewayCode, String nodeId, int channel);

    SensorConfig save(SensorConfig config);
}
