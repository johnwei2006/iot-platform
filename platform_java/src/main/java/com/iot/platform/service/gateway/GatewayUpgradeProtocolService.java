package com.iot.platform.service.gateway;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x5B 网关 OTA 指令下发。 */
@Component
public class GatewayUpgradeProtocolService extends AbstractDownlinkProtocolService {

    public GatewayUpgradeProtocolService(DownlinkService downlinkService) {
        super(ServiceType.GATEWAY_UPGRADE, downlinkService);
    }
}
