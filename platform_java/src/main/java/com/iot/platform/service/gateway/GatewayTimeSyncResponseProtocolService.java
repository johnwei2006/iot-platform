package com.iot.platform.service.gateway;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x03 时间同步反馈。 */
@Component
public class GatewayTimeSyncResponseProtocolService extends AbstractDownlinkProtocolService {

    public GatewayTimeSyncResponseProtocolService(DownlinkService downlinkService) {
        super(ServiceType.GATEWAY_TIME_SYNC_RESPONSE, downlinkService);
    }
}
