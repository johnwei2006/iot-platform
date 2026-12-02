package com.iot.platform.service.device;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x13 网关控制设备配置查询。 */
@Component
public class DeviceConfigQueryProtocolService extends AbstractDownlinkProtocolService {

    public DeviceConfigQueryProtocolService(DownlinkService downlinkService) {
        super(ServiceType.GATEWAY_CONFIG_DEVICE_QUERY, downlinkService);
    }
}
