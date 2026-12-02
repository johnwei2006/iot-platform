package com.iot.platform.service.node;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x0F 网关传感器配置查询。 */
@Component
public class SensorConfigQueryProtocolService extends AbstractDownlinkProtocolService {

    public SensorConfigQueryProtocolService(DownlinkService downlinkService) {
        super(ServiceType.GATEWAY_CONFIG_SENSOR_QUERY, downlinkService);
    }
}
