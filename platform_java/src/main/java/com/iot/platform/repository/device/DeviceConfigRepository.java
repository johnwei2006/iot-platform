package com.iot.platform.repository.device;

import com.iot.platform.model.DeviceConfig;

/** 控制设备配置当前态数据访问。 */
public interface DeviceConfigRepository {

    DeviceConfig findBy(String gatewayCode, String nodeId, int channel);

    DeviceConfig save(DeviceConfig config);
}
