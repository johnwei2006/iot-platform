package com.iot.platform.service.device;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x19 网关设备控制指令。 */
@Component
public class DeviceControlProtocolService extends AbstractDownlinkProtocolService {

    public DeviceControlProtocolService(DownlinkService downlinkService) {
        super(ServiceType.GATEWAY_DEVICE_CONTROL, downlinkService);
    }
}
