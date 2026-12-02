package com.iot.platform.service.gateway;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.protocol.NoopUplinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x5C 网关 OTA 状态上报：当前无落库要求，保留日志。 */
@Component
public class GatewayUpgradeStatusProtocolService extends NoopUplinkProtocolService {

    public GatewayUpgradeStatusProtocolService() {
        super(ServiceType.GATEWAY_UPGRADE_STATUS);
    }
}
