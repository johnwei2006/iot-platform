package com.iot.platform.service.node;

import com.iot.platform.codec.protocol.ServiceType;
import com.iot.platform.service.DownlinkService;
import com.iot.platform.service.protocol.AbstractDownlinkProtocolService;
import org.springframework.stereotype.Component;

/** 0x0D 网关节点配置下发。 */
@Component
public class NodeConfigProtocolService extends AbstractDownlinkProtocolService {

    public NodeConfigProtocolService(DownlinkService downlinkService) {
        super(ServiceType.GATEWAY_CONFIG_NODE, downlinkService);
    }
}
