package com.iot.platform.service.gateway;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.protocol.NoopUplinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x01 网关心跳：空报文，无业务落库动作。 */
@Component
public class GatewayHeartBeatProtocolService extends NoopUplinkProtocolService {

    public GatewayHeartBeatProtocolService() {
        super(ServiceType.GATEWAY_HEART_BEAT);
    }
}
