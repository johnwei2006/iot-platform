package com.iot.platform.service.device;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x1B 网关设备批量控制指令。 */
@Component
public class DeviceControlBatchProtocolService extends AbstractDownlinkProtocolService {

    public DeviceControlBatchProtocolService(DownlinkService downlinkService) {
        super(ServiceType.GATEWAY_DEVICE_CONTROL_BATCH, downlinkService);
    }
}
