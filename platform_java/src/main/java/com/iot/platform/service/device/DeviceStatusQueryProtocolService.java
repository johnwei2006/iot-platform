package com.iot.platform.service.device;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x1D 网关设备状态查询（携带 nodeId）：网关按同一 eventId 以 0x1A 回传设备状态。 */
@Component
public class DeviceStatusQueryProtocolService extends AbstractDownlinkProtocolService {

    public DeviceStatusQueryProtocolService(DownlinkService downlinkService) {
        super(ServiceType.GATEWAY_DEVICE_STATUS_QUERY, downlinkService);
    }
}
