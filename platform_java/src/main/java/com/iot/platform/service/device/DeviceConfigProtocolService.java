package com.iot.platform.service.device;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x15 网关控制设备配置下发。 */
@Component
public class DeviceConfigProtocolService extends AbstractDownlinkProtocolService {

    public DeviceConfigProtocolService(DownlinkService downlinkService) {
        super(ServiceType.GATEWAY_CONFIG_DEVICE, downlinkService);
    }
}
