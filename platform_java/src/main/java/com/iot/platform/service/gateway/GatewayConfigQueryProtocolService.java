package com.iot.platform.service.gateway;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x07 网关配置信息查询：空报文下发。 */
@Component
public class GatewayConfigQueryProtocolService extends AbstractDownlinkProtocolService {

    public GatewayConfigQueryProtocolService(DownlinkService downlinkService) {
        super(ServiceType.GATEWAY_CONFIG_QUERY, downlinkService);
    }
}
