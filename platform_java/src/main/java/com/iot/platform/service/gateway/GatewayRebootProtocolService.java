package com.iot.platform.service.gateway;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x63 网关远程重启。 */
@Component
public class GatewayRebootProtocolService extends AbstractDownlinkProtocolService {

    public GatewayRebootProtocolService(DownlinkService downlinkService) {
        super(ServiceType.GATEWAY_REBOOT, downlinkService);
    }
}
