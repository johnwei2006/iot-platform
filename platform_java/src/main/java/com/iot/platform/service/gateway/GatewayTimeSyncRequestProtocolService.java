package com.iot.platform.service.gateway;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.protocol.NoopUplinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x04 时间同步申请：空报文，无业务落库动作。 */
@Component
public class GatewayTimeSyncRequestProtocolService extends NoopUplinkProtocolService {

    public GatewayTimeSyncRequestProtocolService() {
        super(ServiceType.GATEWAY_TIME_SYNC_REQUEST);
    }
}
