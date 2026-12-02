package com.iot.platform.service.gateway;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.protocol.NoopUplinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x60 GNSS：schema 标记为 unsupported，仅记录告警日志。 */
@Component
public class GatewayGnssProtocolService extends NoopUplinkProtocolService {

    public GatewayGnssProtocolService() {
        super(ServiceType.GATEWAY_GNSS);
    }
}
