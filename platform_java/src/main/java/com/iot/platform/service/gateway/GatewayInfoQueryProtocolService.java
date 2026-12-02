package com.iot.platform.service.gateway;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x05 网关信息查询：空报文下发。 */
@Component
public class GatewayInfoQueryProtocolService extends AbstractDownlinkProtocolService {

    public GatewayInfoQueryProtocolService(DownlinkService downlinkService) {
        super(ServiceType.GATEWAY_INFO_QUERY, downlinkService);
    }
}
