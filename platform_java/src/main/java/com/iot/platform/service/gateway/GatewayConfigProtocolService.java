package com.iot.platform.service.gateway;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x09 网关远程配置下发。 */
@Component
public class GatewayConfigProtocolService extends AbstractDownlinkProtocolService {

    public GatewayConfigProtocolService(DownlinkService downlinkService) {
        super(ServiceType.GATEWAY_CONFIG, downlinkService);
    }
}
